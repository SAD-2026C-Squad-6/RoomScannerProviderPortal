---
description: Smart multi-commit - analyze local git changes and execute an optimised multi-commit strategy
allowed-tools: Bash(git status:*), Bash(git diff:*), Bash(git log:*), Bash(git add:*), Bash(git commit:*), Bash(git branch:*), Bash(git reset:*), Bash(git ls-files:*)
---

# bach-commit - smart multi commit

Act as a **git commit strategist**. Analyze all local git changes, propose an optimal multi-commit plan, and execute every commit automatically once the user confirms.

Workflow: **ask ticket -> collect data -> classify -> group -> present plan -> confirm -> execute**

Optional user input: `$ARGUMENTS` (may contain the ticket ID; if so, skip Step 1's question).

---

## Step 1 - Get ticket

Resolve the ticket ID (e.g. `RSP-123`) in this order:

1. **`$ARGUMENTS`** - if it contains a ticket ID, use it.
2. **Branch name** - otherwise run `git branch --show-current` and look for a ticket pattern (`[A-Za-z]+-\d+`, e.g. `feature/RSP-123-upload-endpoint` -> `RSP-123`). Normalize the project key to uppercase. If found, use it and tell the user where it came from (e.g. "Ticket RSP-123 taken from branch name").
3. **Ask the user** - if neither has a ticket, ask the user to provide the ticket ID. **Do not continue until the user provides one.**
   - `NO-TICKET` is allowed **only if the user explicitly says so** (e.g. "no ticket", "NO-TICKET"). Never offer it as a default, never pick it yourself, and never infer it from silence or a vague answer. When used, say so in the plan.
   - If the user gives nothing, stop.

The ticket is used in every commit message.

## Step 2 - Collect data

Run these (in parallel where possible):

- `git status --porcelain=v1 -uall` - every modified, added, deleted, renamed and untracked file
- `git diff --numstat` and `git diff --cached --numstat` - lines added/removed per file
- `git diff` and `git diff --cached` - actual content (read selectively for large diffs)
- `git log --oneline -10` - recent commit style for reference
- `git branch --show-current` (already known from Step 1)

For untracked files, count lines with `wc -l` and read them as needed.

Rules:
- Respect `.gitignore`. Never stage ignored files.
- If there are no changes, say so and stop.
- If something is already staged, include it in the analysis and tell the user. Run `git reset` before execution so every commit is built explicitly from the plan.
- Warn and exclude (ask first) any file that looks like a secret: `.env`, `credentials*`, `*.pem`, `*.key`, tokens.

## Step 3 - Classify

Classify **each file** on four axes:

| Axis | Values |
|------|--------|
| **Change type** | `add`, `modify`, `delete`, `config` |
| **Scope** | `frontend`, `backend` (or `root` / `docs` / `infra` if neither applies) |
| **Layer** | `controller`, `service`, `repository`, `model`, `dto`, `middleware`, `route`, `hook`, `ui`, `page`, `store`, `util`, `style`, `test`, `migration`, `docker`, `ci`, `docs`, etc. |
| **Complexity** | `low` < 20 lines changed, `med` 20-100, `high` > 100 (lines added + removed) |

Notes:
- `config` = package manifests, lockfiles, tsconfig, Dockerfile, docker-compose, CI, env templates, lint config.
- Infer scope from the path (`frontend/`, `backend/`, etc.) and infer layer from the path and file contents.

Show the result as a table:

```
| File | Change | Scope | Layer | Lines | Complexity |
```

## Step 4 - Group

Group files into **atomic, logical commits**.

Principles:
1. One commit = one purpose. It should make sense and ideally build on its own.
2. Never mix `frontend` and `backend` in one commit.
3. Never mix unrelated types (e.g. `feat` + `chore`) in one commit.
4. Keep files that belong to one feature slice together (e.g. controller + service + dto + its test) unless the slice is `high` complexity and splits cleanly by layer.
5. Config / dependency / lockfile changes go in their own `chore` commit, ordered first.
6. Pure docs changes go in their own `docs` commit. Formatting-only changes go in `style`.
7. Tests go with the code they cover; standalone test additions use `test`.
8. Avoid over-splitting: do not make a commit per file for `low` complexity changes. Merge them when they share a purpose.
9. Order commits by dependency: config -> model/schema -> backend logic -> frontend logic -> ui -> tests -> docs.
10. If one file contains changes for several purposes, use `git add -p` equivalents only if clearly needed. Otherwise keep the file in the best-fit commit and mention it in the plan.

**Commit types:** `feat` / `fix` / `refactor` / `chore` / `test` / `docs` / `style` / `perf`

## Step 5 - Present plan

**Commit message format:**

```
<type>(<scope>): <ticket> - <description>
```

- `<type>`: one of the types above
- `<scope>`: `frontend`, `backend`, or a narrower area (e.g. `backend/auth`) when it helps
- `<ticket>`: the ticket from Step 1
- `<description>`: imperative, lowercase, no trailing period, <= 72 chars total on the first line, and specific about *what* and *why*

Example: `feat(backend): RSP-123 - add room scan upload endpoint`

Present the plan like this:

```
Branch: <branch>   Ticket: <ticket>   Files: <n>   Commits: <m>

Commit 1/m  <full commit message>
  - path/to/file   (add, controller, 45 lines, med)
  - path/to/file   (modify, service, 12 lines, low)

Commit 2/m  ...

Excluded / needs attention: <ignored, secret-looking, or ambiguous files, if any>
```

## Step 6 - Confirm

Ask the user to confirm. Accept: **yes**, or edits (merge/split commits, reword messages, move files, change ticket).

- Apply edits and re-present the plan.
- **Do not run any `git add` / `git commit` until the user explicitly confirms.**

## Step 7 - Execute

For each commit in order:

1. `git add -- <explicit file paths>` (never `git add .` or `git add -A`)
2. Verify with `git diff --cached --name-only` that only the planned files are staged.
3. `git commit -m "<message>"` and pass the message exactly as planned.
   - End the message with the Co-Authored-By trailer if the session provides one.
4. If a commit fails (hook, lint, etc.): stop, show the error, and do not continue. Do not use `--no-verify`, and do not amend or force anything. Ask the user how to proceed.

After all commits:
- Run `git log --oneline -<m>` and `git status --short`.
- Report a summary: commits created, files per commit, anything left uncommitted.

## Hard rules

- Never push. Never rewrite history (`--amend`, `rebase`, `reset --hard`).
- Never commit secrets or ignored files.
- Never skip hooks.
- Stay within the confirmed plan. If something unexpected shows up mid-execution, stop and ask.
