#!/usr/bin/env python3
"""Cross-language verification tests for tools/recovery/decrypt_lifelog.py."""

from __future__ import annotations

import hashlib
import tempfile
import unittest
from pathlib import Path

from decrypt_lifelog import (
    RecoveryError,
    decrypt_lifelog_directory,
    load_bip39_wordlist,
)


def entropy_to_mnemonic_24(entropy: bytes, wordlist: list[str]) -> list[str]:
    """Encode 32-byte entropy into a 24-word BIP-39 phrase for test verification."""
    if len(entropy) != 32:
        raise ValueError(f"Expected 32 bytes, got {len(entropy)}")
    checksum_byte = hashlib.sha256(entropy).digest()[0]
    bit_accumulator = int.from_bytes(entropy + bytes([checksum_byte]), byteorder="big")
    words: list[str] = []
    for word_idx in range(24):
        shift = (23 - word_idx) * 11
        index = (bit_accumulator >> shift) & 0x7FF
        words.append(wordlist[index])
    return words


class DecryptLifelogCrossLanguageTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        recovery_dir = Path(__file__).resolve().parent
        cls.vectors_dir = recovery_dir / "test_vectors"
        cls.sample_lifelog_dir = cls.vectors_dir / "sample_lifelog"
        cls.expected_plain_dir = cls.vectors_dir / "expected_plain"
        cls.wordlist = load_bip39_wordlist()
        cls.phrase = " ".join(entropy_to_mnemonic_24(bytes(range(32)), cls.wordlist))
        cls.passphrase = "lifeos-cross-lang-test-2026"

        if not (cls.sample_lifelog_dir / "_meta" / "encryption_meta.json").is_file():
            raise unittest.SkipTest(
                "Cross-language test fixture not generated yet; run CrossLanguageVectorTest first."
            )

    def _assert_matches_expected_plain(self, decrypted_root: Path) -> None:
        rel_paths = [
            "days/2026-12-10/events_screen.jsonl",
            "days/2026-12-10/media/sample.bin",
        ]
        for rel in rel_paths:
            actual_file = decrypted_root / rel
            expected_file = self.expected_plain_dir / rel
            self.assertTrue(actual_file.is_file(), f"Missing decrypted file: {actual_file}")
            self.assertTrue(expected_file.is_file(), f"Missing expected file: {expected_file}")
            self.assertEqual(
                expected_file.read_bytes(),
                actual_file.read_bytes(),
                f"Byte mismatch for {rel}",
            )

    def test_decrypt_with_bip39_phrase(self) -> None:
        with tempfile.TemporaryDirectory() as tmp_dir:
            out_dir = Path(tmp_dir) / "out_phrase"
            count = decrypt_lifelog_directory(
                input_dir=self.sample_lifelog_dir,
                output_dir=out_dir,
                phrase=self.phrase,
            )
            self.assertEqual(2, count)
            self._assert_matches_expected_plain(out_dir)

    def test_decrypt_with_passphrase(self) -> None:
        with tempfile.TemporaryDirectory() as tmp_dir:
            out_dir = Path(tmp_dir) / "out_passphrase"
            count = decrypt_lifelog_directory(
                input_dir=self.sample_lifelog_dir,
                output_dir=out_dir,
                passphrase=self.passphrase,
            )
            self.assertEqual(2, count)
            self._assert_matches_expected_plain(out_dir)

    def test_rejects_wrong_passphrase_and_bad_checksum(self) -> None:
        with tempfile.TemporaryDirectory() as tmp_dir:
            with self.assertRaises(RecoveryError):
                decrypt_lifelog_directory(
                    input_dir=self.sample_lifelog_dir,
                    output_dir=Path(tmp_dir) / "bad_pass",
                    passphrase="wrong-passphrase-2026",
                )

            bad_words = self.phrase.split()
            bad_words[-1] = "abandon" if bad_words[-1] != "abandon" else "zoo"
            with self.assertRaises(RecoveryError):
                decrypt_lifelog_directory(
                    input_dir=self.sample_lifelog_dir,
                    output_dir=Path(tmp_dir) / "bad_checksum",
                    phrase=" ".join(bad_words),
                )


if __name__ == "__main__":
    unittest.main()
