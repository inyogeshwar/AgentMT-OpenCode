---
name: github-formatting
description: Format AgentMT outputs, documentation, READMEs, issues, and pull requests using GitHub Flavored Markdown (GFM) — headings, styling, alerts, tables, collapsed sections, code blocks, diffs, diagrams, math, task lists, footnotes, autolinks, and issue/PR keywords.
---

# GitHub Flavored Markdown (GFM) Formatting

Use this skill whenever producing structured output in AgentMT, READMEs, release notes, GitHub issues, or pull requests.

## 1. Headings & Structure

- Use `#` through `######` for hierarchy (H1 and H2 render with subtle bottom dividers in AgentMT).
- Separate major sections with blank lines or horizontal rules (`---`).
- Hide author-only notes using HTML comments (`<!-- note -->`); AgentMT strips them outside code fences.

## 2. Text Styling

| Style | Syntax | Example |
| :--- | :--- | :--- |
| Bold | `**text**` or `__text__` | **bold** |
| Italic | `*text*` or `_text_` | *italic* |
| Bold + nested italic | `**a _b_ c**` | **a _b_ c** |
| Bold + italic | `***text***` | ***both*** |
| Strikethrough | `~~text~~` | ~~old~~ |
| Underline | `<ins>text</ins>` | <ins>added</ins> |
| Subscript / Superscript | `<sub>2</sub>` / `<sup>2</sup>` | H<sub>2</sub>O, x<sup>2</sup> |
| Keyboard key | `<kbd>Ctrl</kbd>` | <kbd>Ctrl</kbd>+<kbd>C</kbd> |
| Line break | `<br>` | line 1<br>line 2 |
| Escape syntax | `\*`, `\_`, `` \` ``, `\|` | \*literal\* |

## 3. Quoting & GitHub Alerts

Multi-line blockquotes share one continuous bar:

```markdown
> Line one
> Line two
> > Nested quote
```

Use GitHub Alerts sparingly for important callouts:

```markdown
> [!NOTE]
> Useful context the reader should know.

> [!TIP]
> Helpful advice for doing things better or faster.

> [!IMPORTANT]
> Key information required to succeed.

> [!WARNING]
> Urgent info needing immediate attention.

> [!CAUTION]
> Risks or negative outcomes of certain actions.
```

## 4. Code Blocks, Diffs & Inline Code

- Inline code: `` `value` ``. Use double backticks ```` `` `tick` `` ```` when the snippet itself contains a backtick.
- Always tag fenced code blocks with a language identifier (e.g., ```` ```kotlin ````, ```` ```bash ````, ```` ```json ````).
- Use ```` ```diff ```` for patches (`+` green additions, `-` red removals, `@@` hunk headers).
- Use four backticks (````` ```` `````) when wrapping Markdown that contains triple-backtick fences.
- On GitHub, link permanently to code lines by pressing `y` (permalink) or appending `#L10-L20` to a file URL.

## 5. Tables

Align columns with `:---` (left), `:---:` (center), or `---:` (right). Escape literal pipes inside cells as `\|`:

```markdown
| Feature | Status | Score |
| :--- | :---: | ---: |
| Parser | Done | 100 |
| Escaped `a \| b` | OK | 95 |
```

## 6. Collapsed Sections

Wrap verbose logs, stack traces, or optional details in `<details>`:

```markdown
<details>
<summary>Show full stack trace</summary>

```text
Exception details here...
```
</details>
```

Add `open` (`<details open>`) to start expanded.

## 7. Lists & Task Lists

- Unordered: `-`, `*`, `+` (indent by 2 spaces to nest).
- Ordered: `1.`, `2.`, `3.`.
- Task lists for checklists and PR verification:

```markdown
- [x] Implement parser
- [ ] Run unit tests
  - [ ] Verify edge cases
```

## 8. Diagrams & Mathematical Expressions

- Diagrams: use fenced code blocks with `mermaid`, `geojson`, `topojson`, or `stl` (AgentMT displays a `Diagram · <lang>` header badge).
- Inline math: `$x^2 + y^2 = r^2$` (avoid bare pairs of `$` around prices; escape currency as `\$100`).
- Block math:

```markdown
$$
\sum_{i=1}^{n} i = \frac{n(n+1)}{2}
$$
```

## 9. Links, Images, Footnotes & Autolinks

- Links: `[label](https://example.com)`
- Autolinks: bare `https://...`, `<https://...>`, and email addresses like `user@example.com`.
- Images / attachments: `![Alt text](https://example.com/image.png)` (clickable chip in AgentMT).
- Footnotes: place `[^1]` inline and define `[^1]: Explanation` at the bottom.

## 10. GitHub Issue/PR Keywords & Saved Replies

- Closing keywords in PR descriptions or commit messages: `Closes #12`, `Fixes #34`, `Resolves org/repo#56`.
- For recurring review comments or support answers, keep concise reusable templates (saved replies) under **Settings → Saved replies** on GitHub.
