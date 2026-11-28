---
trigger: always_on
description: mobile-kt — which skills to load for Kotlin and mobile work, and when to run the Kotlin reviewer
---

# mobile-kt

- Before writing, editing or reviewing Kotlin (`.kt`, `.kts`), load the `kotlin-style` skill and follow it.
- In an Android, Kotlin Multiplatform or Compose Multiplatform project, also load `mobile-development` before designing,
  scaffolding, refactoring or reviewing code or Gradle setup.
- To create a new project or bring an existing one to these rules, use the `mobile-scaffold` skill.
- After a large amount of Kotlin work, when a review gate asks for it, or when the user asks for a review, load
  `kotlin-review` and follow its section 0: task context (only requirements the user approved, never your reasons),
  then the review by the `code-reviewer` agent (or a fresh subagent on a cheaper model where there is none). Show the report exactly as returned and apply only the
  findings the user accepts.
