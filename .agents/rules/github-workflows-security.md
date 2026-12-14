---
trigger: glob
globs: ".github/**/*"
description: Security and OpenSSF Scorecard hardening rules for GitHub Actions and templates.
---

# GitHub Actions & Supply-Chain Security Rules

Whenever creating or editing files under `.github/`:

1. **Least-Privilege Tokens**: Always declare top-level `permissions: contents: read` and grant job-level write permissions (`issues: write`, `pull-requests: write`, `security-events: write`, `contents: write`) only to the exact job that requires them.
2. **Safe Checkouts & Shell Quoting**: Set `persist-credentials: false` on `actions/checkout` (unless a release job explicitly pushes tags). Pass untrusted GitHub event fields (`github.event.pull_request.title`, `body`, `head.ref`) through `env:` variables—never interpolate them directly into `run:` shell scripts.
3. **Untrusted Fork Protection**: Never expose `OPENAI_API_KEY`, signing keystores, or write secrets to untrusted fork pull requests (`pull_request_target` with head checkout is strictly forbidden). Gate AI review jobs on same-repo PRs (`github.event.pull_request.head.repo.full_name == github.repository`) and keep the review job read-only.
4. **OpenSSF Scorecard Alignment**: Maintain `ossf/scorecard-action` (publishing SARIF to GitHub Code Scanning) and `.github/dependabot.yml` for `github-actions`, `gradle`, and `pip` (`/tools/recovery`). Keep third-party actions pinned cleanly and avoid `curl | sh` installers.
5. **No Auto-Merge**: Codex review workflows must only post review comments or summaries; final approval and merge remain strictly human.
