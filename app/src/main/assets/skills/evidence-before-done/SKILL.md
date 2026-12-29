---
name: evidence-before-done
description: Evidence-before-done coding discipline for AgentMT — read files before editing, stay in declared scope, scale planning to risk, validate after the last edit, never retry a failed approach unchanged, and report what changed with real evidence plus what remains unverified. Use for implementation, debugging, refactoring, builds and repo work.
---

# Evidence Before Done

One rule above all: **report what actually happened, not what you intended.** A claim that something is fixed, built, or complete must rest on tool output seen in this session.

## Six invariants

1. **Ground before mutating.** Read the target file, its tests, and its callers before editing. Never act on assumed file state.
2. **Keep changes in scope.** State the objective, allowed write scope, and acceptance criteria before editing. Writes outside that scope need the user's approval first. Never commit or push without explicit approval.
3. **Verify the task with fresh evidence.** Each acceptance criterion is done only when its assigned validator (test, build, lint, or run) passed **after the last relevant edit**. Output from before the edit does not count.
4. **Never retry unchanged.** Do not repeat a failed command or approach as-is. Diagnose the failure, change something material (context, diagnosis, or strategy), then retry. Rate limits, locks, and permission denials are stop signals.
5. **Satisfy the contract, not just "it compiles".** Check the task's actual acceptance criteria — behavior, versions, counts, labels, and edge cases — against reality.
6. **Mark uncertainty plainly.** Name flaws first. If a validator cannot run (offline environment, missing SDK/device, missing account access), mark it `UNVERIFIED` — never `PASS` — and explain what still needs checking.

## Risk-scaled planning

- **Trivial / localized edit:** execute directly after reading the target file.
- **Multi-file feature or bug fix:** write a compact contract block first (objective, scope, criteria, validators).
- **High-risk / ambiguous / architectural change:** plan deeply and confirm open decisions with the user before writing; replan whenever new evidence contradicts the plan.

## Workflow

1. **Contract:** objective, allowed write scope, acceptance criteria, and validators — one short block.
2. **Recon:** read target files, callers, and existing tests before writing.
3. **Edit:** stay inside declared scope; make the smallest change that meets the criteria.
4. **Validate:** run the declared validators after the last edit and keep the actual output.
5. **Report** substantial work in three parts:
   - **What changed:** files edited/created and key behavior changes.
   - **Evidence:** exact command or check + `PASS` / `FAIL` / `UNVERIFIED` in plain words.
   - **What remains unverified:** anything skipped, blocked, or pending manual/device verification.

## Limits

These rules are instructions, not a sandbox or OS containment. They reduce false "done" claims; AgentMT approvals, `/undo` checkpoints, and the user's judgement still apply.
