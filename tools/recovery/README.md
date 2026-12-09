# Life OS — Offline Disaster Recovery (`decrypt_lifelog.py`)

This standalone Python script decrypts a `LifeLog/` backup directory (downloaded from Google Drive or copied from device storage) using Google Tink (`StreamingAead` / `AES256_GCM_HKDF_4KB`) and your 24-word BIP-39 recovery phrase or `scrypt` recovery passphrase.

## Prerequisites

```bash
python3 -m venv .venv
source .venv/bin/activate  # On Windows PowerShell: .\.venv\Scripts\Activate.ps1
pip install -r tools/recovery/requirements.txt
```

## Expected `LifeLog/` Structure

```text
LifeLog/
  _meta/
    encryption_meta.json
    dek_keyset.enc
    mk_passphrase.enc   # optional (present if a recovery passphrase was configured)
  days/
    YYYY-MM-DD/
      events_screen.jsonl
      tasks.json
      journal.json
      media/...
```

## Usage Examples

### 1. Decrypt using a 24-word BIP-39 recovery phrase file
```bash
python tools/recovery/decrypt_lifelog.py \
  --input /path/to/LifeLog \
  --output /path/to/decrypted_lifelog \
  --phrase /path/to/recovery_phrase.txt
```

### 2. Decrypt using an interactive passphrase prompt
```bash
python tools/recovery/decrypt_lifelog.py \
  --input /path/to/LifeLog \
  --output /path/to/decrypted_lifelog \
  --prompt-passphrase
```

### 3. Interactive fallback prompt
If neither `--phrase`, `--passphrase`, nor `--prompt-passphrase` is passed, the script prompts interactively for the 24-word BIP-39 phrase and validates its SHA-256 checksum before unwrapping `dek_keyset.enc`.

## Security Notes
- Run recovery on a trusted, offline machine whenever possible.
- Avoid passing sensitive passphrases directly on shell command lines where shell history might record them; prefer `--prompt-passphrase` or a temporary file that you securely delete afterward.
