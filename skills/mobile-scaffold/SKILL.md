---
name: mobile-scaffold
description: Creates a new Android, Kotlin Multiplatform or Compose Multiplatform project, or brings an existing one to the mobile-development and kotlin-style rules — Gradle build-logic, version catalog, detekt with the kotlin-style rule set, layer packages, MVI / navigation / DI base, CI, and the AI-tool setup (skills, reviewer agent, review gate) for the team. Use when asked to scaffold, bootstrap or set up a mobile project, or to add mobile-kt to a project.
---

# Mobile scaffold

Load `kotlin-style` and `mobile-development` first: they define everything this skill creates.
Paths in this skill are relative to this skill's directory. The mobile-kt kit root is two levels up (`../..`).

## 1. Decide before writing anything

Ask only what the project does not already answer:

| Question                                  | Default                                   |
|-------------------------------------------|-------------------------------------------|
| New project or existing one               | look at the working directory             |
| Platforms                                 | Android + iOS with CMP                    |
| Single module or multi-module             | single module                             |
| DI                                        | Koin for KMM / CMP, Hilt for Android only |
| Local database needed                     | no                                        |
| `applicationId` and root package          | ask, no default                           |
| Which AI tools the team uses, and mode    | ask (section 5)                           |

For an existing project: read it first, list what differs from `mobile-development`, and propose a migration plan.
Do not move or rewrite existing code before the user approves the plan.

## 2. Checks that decide libraries

Run them and report the results before creating build files (`mobile-development` → Build logic):

- KSP check for every module that would use KSP; Room vs SQLDelight, Ktorfit vs Ktor follow from it.
- BuildKonfig compatibility with the project's AGP and Kotlin versions (KMM / CMP only).
- Latest stable versions of Kotlin, AGP, Compose Multiplatform, Koin / Hilt, Ktor, Navigation3, detekt 2.

## 3. Create

In this order, building after each step that can break the build:

1. `settings.gradle.kts` with `includeBuild("build-logic")` in `pluginManagement { }` and at top level,
   type-safe project accessors, repositories.
2. `gradle/libs.versions.toml` with every version, library and plugin, including the detekt entries.
3. `build-logic/`: the `convention` module (convention plugin, `findPropertyOrTakeLocal`, `configureApplication`,
   `configureIos` for KMM, `configureDetekt`) and `detekt-rules/` copied from `../mobile-development/assets/detekt/detekt-rules`.
4. `detekt.yml` copied from `../mobile-development/assets/detekt/detekt.yml`.
5. Modules and their build files: plugins, `configure*` calls, dependencies only.
6. Packages per `mobile-development` → Architecture (`data`, `domain`, `presentation`, `infrastructure`, `di`), or
   per Multi-module projects.
7. Base code: `runCatchingSafe`, the MVI base, navigation infrastructure for the chosen DI, DataStore settings,
   DI start-up, the UI kit package with an empty theme.
8. One sample feature through every layer only if the user asks for it.
9. `.gitignore` with `local.properties`, build outputs, IDE files.
10. CI (GitHub Actions): build, unit tests, `./gradlew detekt`, version from `-PversionName` / `-PversionCode`.

Version locally is `1.0.0 (1)`; `applicationId` goes through `configureApplication`.

## 4. Verify

- `./gradlew build` (and an iOS compile task for KMM / CMP).
- `./gradlew detekt` — the new code must produce no findings.
- Report what was created, every check result from section 2, and anything left for the user.

## 5. AI tools for the team

The kit installer connects skills, the reviewer agent and the review gate per tool:

```bash
python3 ../../scripts/install.py <tool> --local    # only for the person running it, nothing committed
python3 ../../scripts/install.py <tool> --shared   # committed for the whole team and CI
python3 ../../scripts/install.py all --shared      # every supported tool at once
```

`<tool>` is `claude`, `codex`, `copilot`, `gemini` or `antigravity`. If `../../scripts/install.py` does not exist
(the skills were copied into the project), tell the user to clone the mobile-kt repository and run it from there.

- **Local** — each developer opts in and can switch it off; nothing in git changes.
- **Shared** — the team enforces it; CI uses the same files. Add the review workflow for the tools the team runs in CI
  from `../../templates/ci/`.

The review gate is switched off per developer with `MOBILE_KT_REVIEW=off` and tuned with `MOBILE_KT_REVIEW_LINES` /
`MOBILE_KT_REVIEW_FILES` (see the kit README for where each tool reads environment variables).
