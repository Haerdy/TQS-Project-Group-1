# Git & Jira Integration Policy

This document defines the branching, commit, and pull request conventions for the project. Following these rules ensures full traceability between source code changes in GitHub and work items (User Stories, Bugs, Tasks) in Jira (Practices PM3 and D1).

---

## 1. Jira Issue Keys

Every work item in Jira is identified by a unique **Issue Key** formatted as `<PROJECT_KEY>-<NUMBER>` (e.g., `TG-04`).

* Every code change **must** be linked to an active Jira issue.
* Do not start implementation without an existing Jira Story, Task, or Bug.

---

## 2. Branch Naming Convention

Direct pushes to `main` are forbidden. All work must be carried out in dedicated branches created from `main`.

* **Format:** `<type>/<ISSUE-KEY>-<short-kebab-case-description>`

### Allowed Types
* `feat/` — New feature or User Story implementation
* `fix/` — Bug fix
* `test/` — Adding or updating automated tests (unit, integration, BDD, E2E)
* `docs/` — Documentation updates (`README.md`, `AGENTS.md`, reports)
* `chore/` — CI/CD pipelines, build configuration, or dependency updates

### Examples
* `feat/TG-14-hospital-tenant-onboarding`
* `fix/TG-29-prevent-negative-payload-capacity`
* `test/TG-14-cucumber-tenant-scenarios`
* `chore/TG-05-sonarqube-quality-gate`

---

## 3. Commit Message Policy

Every commit message **must** start with the corresponding Jira Issue Key so that GitHub for Atlassian automatically links the commit to the Jira Development panel.

* **Format:** `<ISSUE-KEY> <type>: <imperative summary>`

### Rules
1. **Include the Issue Key first:** Always place `<ISSUE-KEY>` at the very beginning of the subject line.
2. **Use imperative mood:** Write `"add"`, `"implement"`, `"fix"`, `"validate"` instead of `"added"` or `"fixes"`.
3. **Keep it concise:** Limit the subject line to 72 characters.
4. **Atomic commits:** Each commit should represent a single logical change.

### Examples
* `TG-14 feat: add hospital creation endpoint and validation`
* `TG-14 test: add unit tests for duplicate hospital name rejection`
* `TG-29 fix: enforce payload capacity strictly greater than zero`
* `TG-05 chore: configure JaCoCo coverage report in GitHub Actions`

---

## 4. Pull Request (PR) Policy

You can find the pull request template in `docs/prTemplate.txt`.

### Merge Requirements
Before a Pull Request can be merged into `main`:
1. **CI Pipeline Passes:** Build, unit tests, and integration tests succeed.
2. **Quality Gate Passes:** SonarQube quality gate on new code is green.
3. **Peer / Human Review:** At least one team member has reviewed and approved the PR (if AI-assisted review is used, a human must still approve the merge and log accepted/rejected findings).
4. **Linked in Jira:** Confirm the branch, commits, and PR appear under the **Development** section of the Jira issue.

---

## 5. Verification & Troubleshooting

* After pushing a branch, commit, or opening a PR, allow up to **5 minutes** for Jira's **Development** panel to synchronize.
* If activity does not appear in Jira:
  1. Verify that the Issue Key is spelled accurately and matches an existing Jira work item.
  2. Check that the **Atlassian** GitHub App has access to the repository under GitHub repository/organization settings.
