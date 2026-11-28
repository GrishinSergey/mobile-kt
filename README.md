# mobile-kt

Rules and tools for writing Kotlin and mobile apps with an AI coding agent, packaged once and connectable to
Claude Code, OpenAI Codex, GitHub Copilot, Gemini CLI and Google Antigravity.

| Part               | What it does                                                                                       |
|--------------------|----------------------------------------------------------------------------------------------------|
| `kotlin-style`     | Kotlin language style: formatting, naming, arguments, immutability, `Flow`, errors, time, coroutines |
| `mobile-development` | Android / KMM / CMP architecture: layers, models, MVI, Navigation3, DI, storage, build-logic, detekt |
| `mobile-scaffold`  | Creates a project (or migrates one) to these rules, and connects the AI tools for the team         |
| `kotlin-review`    | Review: how to start it (task context, the reviewer agent) and how to do it — reads the code and its callers, finds bugs and risks, proposes rewrites |
| `code-reviewer`    | Reviewer agent per tool: fixes the cheaper model, read-only tools and a context clean of the author's reasoning |
| review gate        | Hook that asks for the reviewer after a large amount of Kotlin work                                |
| detekt assets      | `detekt.yml` and a custom `kotlin-style` rule set, copied into projects by `mobile-scaffold`       |

Skills follow the open [Agent Skills](https://agentskills.io) format, so every tool reads the same files.
Agents, hooks and always-on instructions differ per tool; those are thin adapters around the same content.

## How the review works

1. When the agent finishes a turn, `scripts/review-gate.sh` counts Kotlin lines and files changed since the last review
   (uncommitted work against `HEAD`). It costs no tokens.
2. Below the threshold nothing happens. Above it, the hook tells the current agent to review before finishing.
3. The agent loads `kotlin-review`, settles the task context, and starts the `code-reviewer` agent, which sees only
   the approved context and the base — not the author's reasoning — and runs on the model its definition fixes.
   Where a tool has no such agent, a fresh subagent on a cheaper model; without subagents, the agent reviews itself.
4. The reviewer reads the changed files and their callers, traces logic, coroutines, lifecycle and state, runs detekt
   if available, and returns findings ordered by severity, each with the exact code and a rewrite in `kotlin-style`.
5. The agent shows the report as it is and asks which findings to apply. Nothing is applied without your answer.

### Task context

Before the reviewer starts, the agent asks whether to pass the task context (Claude Code shows a menu, other tools ask
in text): no / from this conversation / from a ticket / written by you. If yes, it drafts a dry `TASK CONTEXT` block —
source, goal, numbered requirements, constraints, acceptance criteria, out of scope, attachments — taken only from the
request or the ticket, with nothing about how or why the code was written. You approve, edit or cancel it; only the
approved text reaches the reviewer. The report then starts with a requirements table (done / partly / missing /
contradicted / unclear).

`MOBILE_KT_REVIEW_CONTEXT` switches the behaviour, locally and in CI:

| Value  | Behaviour                                                                                                  |
|--------|------------------------------------------------------------------------------------------------------------|
| `ask`  | default: menu, draft, your approval                                                                        |
| `none` | no questions, review without context                                                                       |
| `auto` | the agent drafts the context from the available sources by the same rules and sends it without asking; the sent block is printed at the top of the report |

In CI the sources are collected by the `.github/actions/task-context` action of this repository: the pull request
description, the issues it closes, or a given text (for example a ticket body fetched by an earlier step). The CI
templates read the mode from the repository variable `MOBILE_KT_REVIEW_CONTEXT` (`none` | `pr` | `issues` | `pr+issues` |
`text`, default `none`; `MOBILE_KT_REVIEW_CONTEXT_TEXT` for `text`). A manual run (`workflow_dispatch`) takes the
pull request number and the mode as inputs, so the team can compare reviews with and without context on the same
pull request. With no usable source the review runs without context.

| Variable                  | Default | Meaning                                   |
|---------------------------|---------|-------------------------------------------|
| `MOBILE_KT_REVIEW`        | `auto`  | `off` disables the review gate            |
| `MOBILE_KT_REVIEW_LINES`  | `300`   | changed Kotlin lines that trigger a review |
| `MOBILE_KT_REVIEW_FILES`  | `10`    | changed Kotlin files that trigger a review |
| `MOBILE_KT_REVIEW_CONTEXT` | `ask`  | task context mode: `ask`, `none`, `auto`   |
| `MOBILE_KT_REVIEW_MODEL`  | from the agent | overrides the reviewer model where the tool allows it per call |

The gate remembers what it has already asked about in `.git/mobile-kt/`, so it asks once per batch of work, and it
starts counting from zero after each commit.

## Local or shared

Every tool can be connected in two ways. Pick per team.

- **Local** — each developer opts in on their own machine and can switch it off. Nothing that git tracks changes.
- **Shared** — the team enforces it: files are committed, every clone and CI get the same setup.

The installer does both:

```bash
git clone https://github.com/GrishinSergey/mobile-kt.git
cd your-project
python3 ../mobile-kt/scripts/install.py <tool> --local
python3 ../mobile-kt/scripts/install.py <tool> --shared
python3 ../mobile-kt/scripts/install.py all --shared
python3 ../mobile-kt/scripts/install.py copilot --shared --ci   # plus the pull request review workflow
```

`<tool>`: `claude`, `codex`, `copilot`, `gemini`, `antigravity`. Re-running it updates the files it wrote and never
duplicates entries. Shared mode puts one copy of the skills in `.agents/skills/` (read by Codex, Copilot, Gemini and
Antigravity) and the review gate in `.mobile-kt/review-gate.sh`; these copies are generated, edit the kit and re-run.

## Claude Code

Plugin and marketplace manifests are in `.claude-plugin/`. The reviewer agent runs on `sonnet`; the alias follows
`ANTHROPIC_DEFAULT_SONNET_MODEL` (on Bedrock it may point to an older Sonnet).

**Local**, per developer, in `.claude/settings.local.json`:

```json
{
  "extraKnownMarketplaces": {
    "mobile-kt": { "source": { "source": "github", "repo": "GrishinSergey/mobile-kt" } }
  },
  "enabledPlugins": { "mobile-kt@mobile-kt": true }
}
```

Or interactively: `/plugin marketplace add GrishinSergey/mobile-kt`, then `/plugin install mobile-kt@mobile-kt`.
Switch it off with `"mobile-kt@mobile-kt": false` in the same file, or only the gate with
`"env": { "MOBILE_KT_REVIEW": "off" }`.

**Shared**: the same keys in the committed `.claude/settings.json` (`install.py claude --shared`). Teammates get the
marketplace after trusting the folder and install the plugin once. A developer can still override it in their own
`.claude/settings.local.json`; to make it impossible to opt out, use managed settings.

**CI**: `templates/ci/claude-review.yml` runs the reviewer on every pull request through `anthropics/claude-code-action`
(`plugin_marketplaces` + `plugins` inputs) and posts the report as a comment.

## OpenAI Codex (CLI, desktop app)

Plugin manifest: `.codex-plugin/plugin.json` (skills + the Stop hook); marketplace: `.agents/plugins/marketplace.json`.
Codex does not load agents from plugins, so the reviewer is `adapters/codex/code-reviewer.toml`, copied by the installer.

**Local**:

```bash
codex plugin marketplace add GrishinSergey/mobile-kt      # then /plugins → install mobile-kt
python3 ../mobile-kt/scripts/install.py codex --local   # ~/.codex/agents/code-reviewer.toml
```

**Shared** (`install.py codex --shared`): `.agents/skills/`, `.codex/agents/code-reviewer.toml`, `.codex/hooks.json` and a
marked block in `AGENTS.md`. Each developer trusts the project and approves the hook once in `/hooks`.

The reviewer model is `model` in the TOML; set it to the cheaper model you use.
Plugins are not available in the Codex IDE extension; there, use the shared project files.

**CI**: `templates/ci/codex-review.yml` (`openai/codex-action`) reviews with the skill from `.agents/skills/`.

## GitHub Copilot (CLI, VS Code, JetBrains, cloud agent, code review)

Plugin manifest: `.github/plugin/plugin.json` (skills, agent, hook). Copilot also reads `.claude-plugin/`.

**Local**:

```bash
copilot plugin install GrishinSergey/mobile-kt
python3 ../mobile-kt/scripts/install.py copilot --local
```

The installer writes `~/.copilot/instructions/`, `~/.copilot/agents/code-reviewer.agent.md`,
`~/.copilot/hooks/mobile-kt.json` and `~/.mobile-kt/review-gate.sh`. In VS Code install the repository as an agent plugin;
VS Code also reads `~/.copilot/skills` and `~/.agents/skills`.

**Shared** (`install.py copilot --shared`): `.agents/skills/`, `.github/agents/code-reviewer.agent.md`,
`.github/hooks/mobile-kt.json` (`agentStop`), `.github/instructions/mobile-kt.instructions.md` (`applyTo` Kotlin).
This is what the cloud agent and code review use; the cloud agent reads agents and hooks from the default branch.

- To pin the reviewer model, add `model:` to `code-reviewer.agent.md` (VS Code, JetBrains, CLI). The cloud agent and
  Copilot code review ignore it.
- Copilot code review on pull requests cannot run a custom agent; it uses the instructions and skills. Turn on
  "Use custom instructions when reviewing pull requests" in the repository settings.

**CI with a custom pipeline**: `install.py copilot --shared --ci` adds `.github/workflows/mobile-kt-copilot-review.yml`
(from `templates/ci/copilot-review.yml`). It runs Copilot CLI on the runner with this kit loaded through `--plugin-dir`
and posts the report on the pull request — one comment, updated on every push. Everything is set with repository
variables; a manual run (`workflow_dispatch`) overrides model, effort and context for one pull request.

| Variable / secret                | Default     | Meaning                                                         |
|----------------------------------|-------------|-----------------------------------------------------------------|
| `MOBILE_KT_REVIEW_TRIGGER`       | `always`    | `always`, `label` (only with the label), `manual` (only by hand) |
| `MOBILE_KT_REVIEW_LABEL`         | `ai-review` | label for `label` mode                                          |
| `MOBILE_KT_REVIEW_DRAFTS`        | `false`     | review draft pull requests                                      |
| `MOBILE_KT_REVIEW_MODEL`         | `auto`      | Copilot model ID, as `/model` lists it in Copilot CLI            |
| `MOBILE_KT_REVIEW_EFFORT`        | `high`      | reasoning effort; not used with `auto`                          |
| `MOBILE_KT_REVIEW_CONTEXT`       | `none`      | task context: `none`, `pr`, `issues`, `pr+issues`, `text`       |
| `MOBILE_KT_REVIEW_CONTEXT_TEXT`  |             | task text for `text`                                            |
| `MOBILE_KT_REVIEW_COMMENT`       | `update`    | `update` one comment, or `new` comment per run                  |
| `MOBILE_KT_REF`                  | `main`      | mobile-kt branch or tag to use                                  |
| secret `COPILOT_GITHUB_TOKEN`    | `GITHUB_TOKEN` | fine-grained PAT with "Copilot Requests"; without it the organization must allow Copilot CLI with `GITHUB_TOKEN` |

Copilot requests are billed to the seat of the token's owner.

## Gemini CLI

Extension manifest: `gemini-extension.json` with `GEMINI.md` (always-on rules), `skills/`, `agents/code-reviewer.md`
and `hooks/hooks.json` (`AfterAgent` review gate).

**Local**:

```bash
gemini extensions install https://github.com/GrishinSergey/mobile-kt
gemini extensions disable mobile-kt --scope workspace      # off for one project
```

**Shared** (`install.py gemini --shared`): `.agents/skills/`, `.gemini/agents/code-reviewer.md`,
`.gemini/settings.json` (`AfterAgent` hook) and a marked block in `GEMINI.md`.


The reviewer uses `model: flash`; another model without editing the file:
`agents.overrides.code-reviewer.modelConfig.model` in `.gemini/settings.json`.

**CI**: `templates/ci/gemini-review.yml` (`google-github-actions/run-gemini-cli`, `extensions` input).

## Google Antigravity

Plugin manifest: `.antigravity-plugin/plugin.json` with `skills/`, `agents/` (model `flash`) and `rules/AGENTS.md`
(always on). Antigravity reads plugin hooks from a root `hooks.json`, which other tools would also pick up, so the
review gate is installed separately.

**Local**:

```bash
agy plugin install https://github.com/GrishinSergey/mobile-kt
python3 ../mobile-kt/scripts/install.py antigravity --local    # Stop hook in ~/.gemini/config/hooks.json
```

**Shared** (`install.py antigravity --shared`): `.agents/skills/`, `.agents/agents/code-reviewer.md`,
`.agents/rules/mobile-kt.md`, `.agents/hooks.json`.

## Repository layout

```
skills/                      shared by every tool
  kotlin-style/  mobile-development/ (+ assets/detekt)  mobile-scaffold/  kotlin-review/
rules/AGENTS.md              always-on instructions, the single source for every tool
agents/code-reviewer.md      reviewer for Gemini CLI and Antigravity
scripts/
  review-gate.sh             the review gate, one script, output format per tool
  session-context.sh         always-on instructions for Claude Code's SessionStart
  install.py                 local / shared installer
adapters/
  claude/                    reviewer agent (sonnet) and hooks for Claude Code
  codex/                     reviewer TOML and Stop hook for Codex
  copilot/                   reviewer .agent.md and agentStop hook for Copilot
  antigravity/               Stop hook for Antigravity
hooks/hooks.json             Gemini CLI hooks (Claude Code ignores the event)
templates/ci/                pull request review workflows
.claude-plugin/  .codex-plugin/  .agents/plugins/  .github/plugin/  .antigravity-plugin/  gemini-extension.json
```

## Status

| Tool         | Verified                                                                                      |
|--------------|-----------------------------------------------------------------------------------------------|
| Claude Code  | `claude plugin validate`; end-to-end run: SessionStart context, Stop gate, `code-reviewer` agent on Sonnet started from the skill |
| Codex        | written from the Codex docs, not run yet                                                      |
| Copilot      | review command of the CI workflow run locally with Copilot CLI 1.0.100; workflow itself not run on GitHub yet |
| Gemini CLI   | written from the gemini-cli docs, not run yet                                                 |
| Antigravity  | written from the Antigravity docs, not run yet                                                |
