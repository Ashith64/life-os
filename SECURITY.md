# Security Policy

## Supported Versions

Life OS is currently in active pre-1.0 development on the `ui-v2` branch. Security fixes are applied to the latest release and the default branch.

| Version | Supported |
| :--- | :--- |
| `0.1.x-alpha` / `ui-v2` (HEAD) | Yes |
| Earlier commits | No |

## Reporting a Vulnerability

If you discover a security or privacy vulnerability in **Life OS** (for example, in the Tink `StreamingAead` encryption flow, BIP-39 recovery key wrapping, `scrypt` passphrase derivation, Room storage, biometric lock, Google Drive sync, or the Python recovery CLI):

1. **Do not** open a public GitHub issue with exploit details.
2. Report it privately via [GitHub Security Advisories](https://github.com/Ashith64/life-os/security/advisories/new) or email the maintainer directly at `ashithnaren9@gmail.com`.
3. Include:
   - Affected component and file paths
   - Steps to reproduce or proof-of-concept
   - Potential security or privacy impact

### Disclosure Timeline

- **Acknowledgment:** Within **72 hours** of receiving a report.
- **Triage & Assessment:** Within **7 days**, including severity assessment and planned remediation window.
- **Coordinated Disclosure:** A fix and security advisory will be published before public disclosure, with credit to the reporter unless anonymity is requested.

## Cryptographic & Privacy Design

- **At-rest & backup encryption:** Google Tink `StreamingAead` (`AES256_GCM_HKDF_4KB`) with a 256-bit master key, 24-word BIP-39 recovery phrase, and `scrypt` passphrase-wrapped key backup.
- **Screen protection:** `FLAG_SECURE` enabled on sensitive screens alongside `androidx.biometric` lock with device credential fallback.
- **Minimal OAuth scope:** Google Drive integration uses `drive.file` only, restricting access exclusively to files created by Life OS.
- **Zero third-party SDKs:** No analytics, ad, or crash-reporting libraries.
