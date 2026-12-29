---
name: skill-authoring
description: Create or refine reusable AgentMT SKILL.md workflows with crisp trigger descriptions, clear boundaries, step-by-step instructions, and verification rules. Use when the user asks to create, update, or package a skill.
---

# Creating Reusable Skills (`SKILL.md`)

A skill turns a repeatable task into a concise, reliable playbook that AgentMT loads on demand via `load_skill`.

## Where skills live

- **Built-in (bundled in app):** `app/src/main/assets/skills/<slug>/SKILL.md`
- **Project / user skills:** `<project>/.agentmt/skills/<slug>/SKILL.md` or the user's skills folder in app storage.

## 5-step authoring workflow

1. **Pick a repeatable task.** Focus on one workflow the user does repeatedly (formatting, debugging, browser automation, release checks). Avoid vague "do everything" skills.
2. **Write sharp frontmatter.**
   - `name`: lowercase kebab-case slug matching the folder name.
   - `description`: 1–2 sentences saying **what it does** and **when to load it** (this is what triggers `load_skill`).
3. **Structure the instructions clearly:**
   - **Goal & scope:** what the skill covers and what stays out of scope.
   - **Workflow steps:** short, numbered, concrete actions referencing AgentMT's *real* tool names.
   - **Boundaries & safety:** what requires user confirmation, what must never be retried blindly, and how to handle missing/offline tools.
   - **Verification:** how to prove the result worked (`PASS` / `FAIL` / `UNVERIFIED`).
4. **Keep it concise.** Short, scannable markdown beats long essays — models follow crisp rules more reliably and use fewer tokens.
5. **Review before shipping.** Verify YAML frontmatter is valid, tool names match the codebase, no secrets or personal paths are hardcoded, and no unverified claims appear.

## Minimal template

```markdown
---
name: my-skill
description: Short summary of what this skill does and when to load it.
---

# Skill Title

One-line goal.

## Rules
1. Read relevant files/state before acting.
2. Stay inside the requested scope.
3. Verify the result with fresh output.

## Workflow
1. ...
2. ...
3. Report what changed, evidence, and anything unverified.
```
