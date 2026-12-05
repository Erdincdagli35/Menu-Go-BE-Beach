# Git History Secret Exposure Audit and Cleanup Plan

**Audit date:** 2026-11-28  
**Scope:** Repository refs and reachable history visible through the connected GitHub repository API.  
**Classification:** Security-sensitive. This report intentionally contains no secret values, token fragments, database URLs, or credential-bearing connection strings.

## Executive summary

The repository history contains two confirmed categories of exposed credentials:

1. **Telegram bot credentials** were introduced in `src/main/java/com/edsoft/ed/soft/service/BeachMenuService.java` by commit `ec0e480590` (2026-04-20). The source held a bot token and chat ID as literals.
2. **PostgreSQL connection credentials** were committed in `src/main/resources/application.yml`, including commit `e6f5b8be18` (2026-04-23) and subsequent configuration edits on 2026-04-24. Treat the committed database password as compromised.

Removing values from the current file does **not** remove them from Git objects, earlier commits, other branch tips, clones, or cached pull-request references.

At the time of this audit, the current `test` branch tip has environment-based Telegram and database configuration. However, the old credential-bearing commits remain in its ancestry. The current `master` and `production` branch tips still have literal Telegram configuration and literal database connection configuration; `development` also has literal database configuration.

**No history rewrite, force-push, branch/tag deletion, credential rotation, repository setting change, or deployment was performed.**

## Confirmed exposure points

| Exposure | First confirmed commit / period | File | Current assessment |
|---|---|---|---|
| Telegram bot token and chat ID | `ec0e480590`, 2026-04-20 | `src/main/java/com/edsoft/ed/soft/service/BeachMenuService.java` | Treat token as compromised; rotate with BotFather before cleanup. |
| PostgreSQL connection details | `e6f5b8be18`, 2026-04-23; follow-up edits 2026-04-24 | `src/main/resources/application.yml` | Treat committed DB password as compromised; rotate in Railway before cleanup. |

The audit inspected commit history and current file contents without copying any secret values into this report. Code search was also used to confirm the historical Telegram and database configuration locations.

## Branch-tip inventory

Fourteen branch refs were visible during the audit. Results below describe the **current tip contents**, not the full ancestry (which can still contain old credentials).

| Branch | Telegram literals at tip | DB literals at tip |
|---|---:|---:|
| `chore/kuzey-git-history-cleanup-plan` | No | No |
| `chore/kuzey-secret-config` | Yes | No |
| `chore/kuzey-secret-config-test` | Yes | No |
| `development` | Yes | Yes |
| `feature/ekin-order-ui-tests` | Yes | No |
| `feature/kuzey-auth-cors-csrf-db-checks` | Yes | No |
| `feature/kuzey-credential-rotation` | No | No |
| `feature/kuzey-security-connectivity-audit` | Yes | No |
| `feature/mira-backend-service-tests` | Yes | No |
| `feature/ruzgar-backend-qa` | Yes | No |
| `fix/test-database-env-config` | Yes | No |
| `master` | Yes | Yes |
| `production` | Yes | Yes |
| `test` | No | No |

A clean branch tip is not proof that its reachable history is clean. The audit branch was fast-forwarded to the latest `test` head after the initial branch-tip snapshot; its current tip no longer contains the Telegram literals, but the historical commits remain ancestors of the active development lines and must be addressed in a coordinated rewrite after rotation.

## Pull requests, forks, tags, and clones

- The repository metadata reported **0 public forks** at audit time. This does not establish that no private copies, downloaded archives, or local clones exist.
- The connected GitHub API did not provide a conclusive tag inventory in this audit. Verify tags with a local mirror and `git ls-remote --tags origin` before any rewrite.
- The audit verified the merged database-configuration PR (#2), secret-handling/runbook PR (#3), and Telegram externalization PR (#10). PR #10 is now reported by GitHub as merged into `test`; its merge commit is `03fb0dcc8d7309f413e15212b8e806b6d803eb27`.
- Public repository clones and any copies outside GitHub cannot be enumerated. Collaborators, CI systems, deployment systems, local backups, and any downstream consumers must be contacted and treated as potentially holding the old history.

## Required cleanup sequence

### Phase 1 — rotate and revoke first

1. Rotate the PostgreSQL credential in Railway. Update every service that legitimately uses it, verify the backend can connect and perform the required smoke tests, then revoke the old credential.
2. Rotate the Telegram bot token with BotFather. Configure the replacement only through deployment environment variables; verify a notification using the new token, then revoke the old token.
3. Review database and Telegram access/activity logs for unexpected use during the exposure window.
4. Record rotation completion without recording the new values in Git, issues, PRs, chat, screenshots, or build logs.

**Do not start history rewriting until both credential owners confirm rotation and old-credential revocation.** History cleanup does not replace rotation.

### Phase 2 — prepare a controlled rewrite

1. Announce a repository maintenance window. Freeze pushes, merges, releases, and deployments for the duration.
2. Create a fresh local mirror of the repository and inventory every branch and tag with `git ls-remote --heads --tags origin`.
3. Create an encrypted, access-restricted pre-cleanup backup (for example, a Git bundle). The backup itself contains the exposed history and must be handled as sensitive material; do not upload it to ordinary project storage.
4. Identify all affected file paths and commit ranges. Prepare a local, untracked replacement file for `git-filter-repo --replace-text`; do not put actual secret values in the repository or this report.
5. Test the rewrite against a disposable mirror first. Verify the rewritten tree and history, all branch/tag refs, build/test behavior, and application configuration before touching the canonical remote.
6. Agree on the exact ref list and rollback owner with the Product Owner.

### Phase 3 — rewrite and publish (requires separate Product Owner approval)

1. Use `git-filter-repo` in the disposable mirror to replace the exposed values across all affected historical commits. Preserve legitimate application behavior and current environment-based configuration.
2. Run a redacted secret scan across all refs and inspect the rewritten history. Confirm that the known exposure patterns no longer match and that no secret values are printed by the scanner.
3. After explicit approval, force-push the rewritten branch and tag refs as one coordinated operation. Do not push only `master` or only `test`; every affected ref must be considered.
4. Ask collaborators to discard old local branches and **re-clone** from the rewritten remote. If preserving local work is necessary, provide case-by-case rebase guidance; do not merge old history back.
5. Update open PR heads, CI references, deployment checkouts, automation, and any downstream repositories to use the rewritten commit graph.
6. Verify GitHub branch/tag refs, commit searches, PR refs, and a fresh clone. If old commit pages or cached references remain accessible, contact GitHub Support for sensitive-data removal guidance.

## Backup and rollback limits

- Keep the pre-cleanup bundle encrypted, offline or in a restricted security location, with access logged and a retention/deletion owner.
- A backup restore can reintroduce the exposed Git history. It must never be used to restore old credentials or republish the original refs.
- If the rewrite causes application or build regressions, roll back application code/configuration selectively while keeping the rotated credentials active. Do not force-push the old exposed refs as a rollback.
- After GitHub refs are rewritten, old clones, forks, cached views, artifacts, and downloaded archives may still retain the old objects. Rewriting the canonical repository cannot guarantee deletion of every external copy.

## Verification checklist

- [ ] PostgreSQL credential rotated; all consumers updated; old credential revoked.
- [ ] Telegram bot token rotated; new token verified; old token revoked.
- [ ] Maintenance window and push/merge freeze announced.
- [ ] All branch and tag refs inventoried from a fresh mirror.
- [ ] Encrypted restricted backup created and access owner assigned.
- [ ] Rewrite rehearsed in a disposable mirror.
- [ ] Secret scan across all rewritten refs completed in redacted mode.
- [ ] Build, automated tests, and application smoke tests pass.
- [ ] All approved refs force-pushed in one coordinated operation.
- [ ] Collaborators and CI/deployment consumers re-cloned or safely migrated.
- [ ] Fresh clone and GitHub refs verified; cached references escalated if needed.

## Audit limitations

This was a read-only GitHub-side audit of the repository refs and history available through the connected API. It did not inspect private developer machines, CI caches, Railway backups, private copies, downloaded ZIP files, or third-party caches. Tag enumeration was not conclusively available through the connector. Those checks remain required during the approved local-mirror phase.

## Change record

This document is an audit and proposed plan only. It does not authorize or perform credential rotation, Git history rewriting, force-push, ref deletion, repository setting changes, merge, or deployment.
