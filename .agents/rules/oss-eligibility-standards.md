---
trigger: always_on
description: Open-source maintainer, documentation, testing, and truthfulness standards for Life OS.
---

# Open-Source Maintainer & Eligibility Standards

When creating or modifying files in this repository, enforce these standing rules:

1. **Documentation & Onboarding**
   - Keep `README.md` clear, honest, and actionable: problem solved, privacy/security architecture, 60-second quickstart, build/test commands, disaster recovery CLI usage, roadmap, and contributing/security links.
   - Maintain `CHANGELOG.md` following Keep a Changelog and Semantic Versioning (`vX.Y.Z`).
2. **Community Health Files**
   - Preserve and keep accurate: `LICENSE` (Apache-2.0), `NOTICE`, `SECURITY.md` (with private vulnerability reporting and 72-hour acknowledgment SLA), `CONTRIBUTING.md` (local setup + PR workflow + AI-assisted PR review policy), `CODE_OF_CONDUCT.md` (Contributor Covenant 2.1), `.github/CODEOWNERS`, `.github/ISSUE_TEMPLATE/`, and `.github/PULL_REQUEST_TEMPLATE.md`.
3. **Code & Test Discipline**
   - Add unit/integration tests for every new module or bug fix, including edge cases and failure modes.
   - Ensure zero Android lint errors, zero failing unit tests, and zero committed build artifacts, APKs, or binary blobs (OpenSSF Binary-Artifacts check).
4. **No Fake Signals**
   - Never generate fake git commits, artificial benchmark claims, or fabricated star/download numbers. All evidence in `docs/codex-for-oss-evidence.md` must come from verified local commands or live GitHub/registry badges.
