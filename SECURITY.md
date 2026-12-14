# Security Policy

## Reporting a Vulnerability

If you discover a security or privacy vulnerability in **Life OS** (for example, in the Tink `StreamingAead` encryption flow, BIP-39 recovery key wrapping, Room storage, biometric lock, or Google Drive sync):

1. **Do not** open a public GitHub issue with exploit details.
2. Please report it privately via [GitHub Security Advisories](https://github.com/Ashith64/life-os/security/advisories/new) or by contacting the maintainer directly at `ashithnaren9@gmail.com`.
3. Include:
   - Affected component/file paths
   - Steps to reproduce or proof-of-concept
   - Potential impact

We aim to acknowledge reports within 72 hours and coordinate a fix before public disclosure.

## Cryptographic & Privacy Design

- **At-rest & backup encryption:** Google Tink `StreamingAead` with a 256-bit master key, 24-word BIP-39 recovery phrase, and Argon2id/scrypt passphrase-wrapped backup.
- **Screen protection:** `FLAG_SECURE` enabled on sensitive screens alongside `androidx.biometric` lock.
- **Minimal OAuth scope:** Google Drive integration uses `drive.file` only, restricting access exclusively to files created by Life OS.
- **Zero third-party SDKs:** No analytics, ad, or crash-reporting libraries.
