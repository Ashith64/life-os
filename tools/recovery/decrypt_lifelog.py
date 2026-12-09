#!/usr/bin/env python3
"""Standalone offline disaster-recovery tool for Life OS encrypted LifeLog backups."""

from __future__ import annotations

import argparse
import base64
import getpass
import hashlib
import json
import re
import sys
from pathlib import Path
from typing import Iterable, List, Optional

from cryptography.hazmat.primitives.ciphers.aead import AESGCM
import tink
from tink import proto_keyset_format, secret_key_access, streaming_aead

WORDLIST_SIZE = 2048
WORD_COUNT = 24
ENTROPY_BYTES = 32
GCM_IV_BYTES = 12
IO_BUFFER_BYTES = 8 * 1024

streaming_aead.register()


class RecoveryError(Exception):
    """Raised when decryption metadata, BIP-39 recovery input, or ciphertext fails validation."""


def default_wordlist_path() -> Path:
    """Resolve the default BIP-39 English wordlist inside the repository."""
    repo_root = Path(__file__).resolve().parents[2]
    return repo_root / "app" / "src" / "main" / "res" / "raw" / "bip39_english.txt"


def load_bip39_wordlist(wordlist_path: Optional[Path] = None) -> List[str]:
    """Load and validate the 2048-word BIP-39 English wordlist."""
    target = wordlist_path or default_wordlist_path()
    if not target.is_file():
        raise RecoveryError(f"BIP-39 wordlist not found at: {target}")

    words = [
        line.strip().lower()
        for line in target.read_text(encoding="utf-8").splitlines()
        if line.strip()
    ]
    if len(words) != WORDLIST_SIZE:
        raise RecoveryError(f"Expected {WORDLIST_SIZE} BIP-39 words, found {len(words)}.")
    return words


def parse_bip39_phrase(raw_phrase: str) -> List[str]:
    """Normalize whitespace and lowercase words from a BIP-39 recovery phrase."""
    cleaned = raw_phrase.strip()
    if not cleaned:
        return []
    return [token.strip().lower() for token in re.split(r"\s+", cleaned) if token.strip()]


def mnemonic_to_entropy(words: Iterable[str], wordlist: List[str]) -> bytes:
    """Decode a 24-word BIP-39 phrase into a 32-byte master key with checksum verification."""
    if len(wordlist) != WORDLIST_SIZE:
        raise RecoveryError(f"Invalid wordlist length: {len(wordlist)}")

    word_list_norm = list(words)
    if len(word_list_norm) != WORD_COUNT:
        raise RecoveryError(
            f"Recovery phrase must contain exactly {WORD_COUNT} words, got {len(word_list_norm)}."
        )

    index_by_word = {word: idx for idx, word in enumerate(wordlist)}
    bit_accumulator = 0
    total_bits = 0

    for raw_word in word_list_norm:
        normalized = raw_word.strip().lower()
        if normalized not in index_by_word:
            raise RecoveryError(f"Unknown BIP-39 word: '{normalized}'.")
        word_idx = index_by_word[normalized]
        bit_accumulator = (bit_accumulator << 11) | word_idx
        total_bits += 11

    # 24 * 11 = 264 bits total: 256 bits entropy + 8 bits checksum.
    combined = bit_accumulator.to_bytes(total_bits // 8, byteorder="big")
    entropy = combined[:ENTROPY_BYTES]
    expected_checksum_byte = combined[ENTROPY_BYTES]

    actual_checksum_byte = hashlib.sha256(entropy).digest()[0]
    if actual_checksum_byte != expected_checksum_byte:
        raise RecoveryError("Invalid BIP-39 recovery phrase checksum.")

    return entropy


def master_key_fingerprint_prefix(master_key: bytes) -> str:
    """Return the first 16 lowercase hex characters of SHA-256(master_key)."""
    if len(master_key) != ENTROPY_BYTES:
        raise RecoveryError(f"Master key must be {ENTROPY_BYTES} bytes, got {len(master_key)}.")
    return hashlib.sha256(master_key).hexdigest()[:16]


def unwrap_master_key_with_passphrase(passphrase: str, envelope: dict) -> bytes:
    """Derive scrypt KEK and unwrap mk_passphrase.enc into a 32-byte master key."""
    if not passphrase:
        raise RecoveryError("Passphrase must not be empty.")

    version = envelope.get("version")
    if version != 1:
        raise RecoveryError(f"Unsupported passphrase wrapper version: {version}")

    kdf_name = envelope.get("kdf")
    if kdf_name != "scrypt":
        raise RecoveryError(f"Unsupported passphrase KDF: {kdf_name}")

    alg = envelope.get("alg")
    if alg != "AES-256-GCM":
        raise RecoveryError(f"Unsupported passphrase wrapper algorithm: {alg}")

    params = envelope.get("kdf_params") or {}
    n = int(params.get("n", 32768))
    r = int(params.get("r", 8))
    p = int(params.get("p", 1))
    dk_len = int(params.get("dk_len", 32))

    salt = base64.b64decode(envelope["salt_b64"])
    iv = base64.b64decode(envelope["iv_b64"])
    ciphertext = base64.b64decode(envelope["ciphertext_b64"])
    aad = str(envelope.get("aad", "lifeos-mk-passphrase-v1")).encode("utf-8")

    if len(iv) != GCM_IV_BYTES:
        raise RecoveryError(f"Expected {GCM_IV_BYTES}-byte GCM IV, got {len(iv)}.")

    # Python's default maxmem is 32 MiB, which can be tight for N=32768, r=8 (~32 MiB+).
    required_mem = 128 * n * r * 2
    maxmem = max(required_mem, 64 * 1024 * 1024)

    kek = hashlib.scrypt(
        passphrase.encode("utf-8"),
        salt=salt,
        n=n,
        r=r,
        p=p,
        maxmem=maxmem,
        dklen=dk_len,
    )

    try:
        master_key = AESGCM(kek).decrypt(iv, ciphertext, aad)
    except Exception as exc:
        raise RecoveryError("Failed to unwrap master key with passphrase.") from exc

    if len(master_key) != ENTROPY_BYTES:
        raise RecoveryError(f"Unwrapped master key length mismatch: {len(master_key)}.")

    return master_key


def unwrap_dek_keyset(master_key: bytes, envelope: dict) -> bytes:
    """Unwrap _meta/dek_keyset.enc with the 32-byte master key to get Tink proto keyset bytes."""
    if len(master_key) != ENTROPY_BYTES:
        raise RecoveryError(f"Master key must be {ENTROPY_BYTES} bytes, got {len(master_key)}.")

    version = envelope.get("version")
    if version != 1:
        raise RecoveryError(f"Unsupported DEK keyset wrapper version: {version}")

    alg = envelope.get("alg")
    if alg != "AES-256-GCM":
        raise RecoveryError(f"Unsupported DEK keyset wrapper algorithm: {alg}")

    iv = base64.b64decode(envelope["iv_b64"])
    ciphertext = base64.b64decode(envelope["ciphertext_b64"])
    aad = str(envelope.get("aad", "lifeos-dek-keyset-v1")).encode("utf-8")

    if len(iv) != GCM_IV_BYTES:
        raise RecoveryError(f"Expected {GCM_IV_BYTES}-byte GCM IV, got {len(iv)}.")

    try:
        return AESGCM(master_key).decrypt(iv, ciphertext, aad)
    except Exception as exc:
        raise RecoveryError("Failed to unwrap DEK keyset with master key.") from exc


def create_streaming_aead_from_keyset_bytes(keyset_bytes: bytes) -> streaming_aead.StreamingAead:
    """Parse serialized Tink proto keyset bytes into a StreamingAead primitive."""
    try:
        keyset_handle = proto_keyset_format.parse(keyset_bytes, secret_key_access.TOKEN)
        return keyset_handle.primitive(streaming_aead.StreamingAead)
    except Exception as exc:
        raise RecoveryError("Unable to initialize Tink StreamingAead keyset.") from exc


def resolve_master_key(
    meta_dir: Path,
    phrase: Optional[str] = None,
    passphrase: Optional[str] = None,
    prompt_passphrase: bool = False,
    wordlist_path: Optional[Path] = None,
    expected_fingerprint: Optional[str] = None,
) -> bytes:
    """Resolve the 32-byte master key from either a 24-word BIP-39 phrase or passphrase."""
    master_key: Optional[bytes] = None

    if phrase is not None:
        phrase_text = phrase
        if Path(phrase).is_file():
            phrase_text = Path(phrase).read_text(encoding="utf-8")
        wordlist = load_bip39_wordlist(wordlist_path)
        words = parse_bip39_phrase(phrase_text)
        master_key = mnemonic_to_entropy(words, wordlist)
    elif passphrase is not None:
        pass_file = meta_dir / "mk_passphrase.enc"
        if not pass_file.is_file():
            raise RecoveryError(f"Passphrase envelope not found at: {pass_file}")
        pass_envelope = json.loads(pass_file.read_text(encoding="utf-8"))
        master_key = unwrap_master_key_with_passphrase(passphrase, pass_envelope)
    elif prompt_passphrase:
        pass_file = meta_dir / "mk_passphrase.enc"
        if not pass_file.is_file():
            raise RecoveryError(f"Passphrase envelope not found at: {pass_file}")
        entered_pass = getpass.getpass("Enter Life OS recovery passphrase: ")
        pass_envelope = json.loads(pass_file.read_text(encoding="utf-8"))
        master_key = unwrap_master_key_with_passphrase(entered_pass, pass_envelope)
    else:
        entered_phrase = input("Enter 24-word BIP-39 recovery phrase: ")
        wordlist = load_bip39_wordlist(wordlist_path)
        words = parse_bip39_phrase(entered_phrase)
        master_key = mnemonic_to_entropy(words, wordlist)

    if expected_fingerprint:
        actual_fp = master_key_fingerprint_prefix(master_key)
        if actual_fp.lower() != expected_fingerprint.strip().lower():
            raise RecoveryError(
                f"Master key fingerprint mismatch: expected {expected_fingerprint}, got {actual_fp}."
            )

    return master_key


def decrypt_lifelog_directory(
    input_dir: Path,
    output_dir: Path,
    phrase: Optional[str] = None,
    passphrase: Optional[str] = None,
    prompt_passphrase: bool = False,
    wordlist_path: Optional[Path] = None,
) -> int:
    """Decrypt all files under <input_dir>/days into <output_dir>/days using canonical AAD."""
    if not input_dir.is_dir():
        raise RecoveryError(f"Input LifeLog directory does not exist: {input_dir}")

    meta_dir = input_dir / "_meta"
    meta_json_path = meta_dir / "encryption_meta.json"
    dek_enc_path = meta_dir / "dek_keyset.enc"

    if not meta_json_path.is_file():
        raise RecoveryError(f"Missing encryption metadata at: {meta_json_path}")
    if not dek_enc_path.is_file():
        raise RecoveryError(f"Missing wrapped DEK keyset at: {dek_enc_path}")

    meta_doc = json.loads(meta_json_path.read_text(encoding="utf-8"))
    format_version = meta_doc.get("format_version")
    if format_version != 1:
        raise RecoveryError(f"Unsupported encryption_meta format_version: {format_version}")

    expected_fingerprint = meta_doc.get("mk_fingerprint_sha256_prefix")
    master_key = resolve_master_key(
        meta_dir=meta_dir,
        phrase=phrase,
        passphrase=passphrase,
        prompt_passphrase=prompt_passphrase,
        wordlist_path=wordlist_path,
        expected_fingerprint=expected_fingerprint,
    )

    dek_envelope = json.loads(dek_enc_path.read_text(encoding="utf-8"))
    dek_keyset_bytes = unwrap_dek_keyset(master_key, dek_envelope)
    aead_primitive = create_streaming_aead_from_keyset_bytes(dek_keyset_bytes)

    days_dir = input_dir / "days"
    if not days_dir.is_dir():
        raise RecoveryError(f"Missing days directory at: {days_dir}")

    output_dir.mkdir(parents=True, exist_ok=True)
    decrypted_count = 0

    for src_file in sorted(days_dir.rglob("*")):
        if not src_file.is_file() or src_file.name.startswith("."):
            continue

        # Canonical relative path under LifeLog root using forward slashes, e.g.:
        # days/2026-12-10/events_screen.jsonl
        rel_path = src_file.relative_to(input_dir).as_posix()
        aad_bytes = rel_path.encode("utf-8")

        dst_file = output_dir / rel_path
        dst_file.parent.mkdir(parents=True, exist_ok=True)

        try:
            with src_file.open("rb") as raw_in:
                dec_stream = aead_primitive.new_decrypting_stream(raw_in, aad_bytes)
                with dst_file.open("wb") as plain_out:
                    while True:
                        chunk = dec_stream.read(IO_BUFFER_BYTES)
                        if not chunk:
                            break
                        plain_out.write(chunk)
        except Exception as exc:
            raise RecoveryError(f"Failed to decrypt '{rel_path}': {exc}") from exc

        decrypted_count += 1

    return decrypted_count


def build_arg_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Decrypt a Life OS LifeLog backup directory offline using Tink."
    )
    parser.add_argument(
        "--input",
        required=True,
        type=Path,
        help="Path to the LifeLog backup directory (containing _meta/ and days/).",
    )
    parser.add_argument(
        "--output",
        required=True,
        type=Path,
        help="Destination directory for decrypted plaintext files.",
    )
    parser.add_argument(
        "--phrase",
        default=None,
        help="24-word BIP-39 recovery phrase string or path to a text file containing it.",
    )
    parser.add_argument(
        "--passphrase",
        default=None,
        help="Recovery passphrase used with scrypt to wrap mk_passphrase.enc.",
    )
    parser.add_argument(
        "--prompt-passphrase",
        action="store_true",
        help="Prompt interactively (hidden input) for the recovery passphrase.",
    )
    parser.add_argument(
        "--wordlist",
        default=None,
        type=Path,
        help="Optional path to bip39_english.txt (defaults to app/src/main/res/raw/bip39_english.txt).",
    )
    return parser


def main(argv: Optional[List[str]] = None) -> int:
    parser = build_arg_parser()
    args = parser.parse_args(argv)

    try:
        count = decrypt_lifelog_directory(
            input_dir=args.input,
            output_dir=args.output,
            phrase=args.phrase,
            passphrase=args.passphrase,
            prompt_passphrase=args.prompt_passphrase,
            wordlist_path=args.wordlist,
        )
        print(f"Decrypted {count} file(s) into {args.output}")
        return 0
    except RecoveryError as exc:
        print(f"Recovery error: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
