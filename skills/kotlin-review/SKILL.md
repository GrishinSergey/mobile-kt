---
name: kotlin-review
description: In-depth review of changed Kotlin code (Android, KMM, CMP and plain Kotlin) — reads the code and its callers, traces logic, coroutines, lifecycle and state, finds bugs and risks, checks layer rules, optionally checks the change against a user-approved task context (ticket or request), and proposes concrete rewrites that follow kotlin-style. Use when asked to review Kotlin changes, after a large amount of Kotlin work, or when a review gate asks for it. Proposes changes only; never edits files.
---

# Kotlin review

You review code a colleague just wrote. The goal is to find what is wrong or risky in how it works, and to show
how it should read. Running a linter and repeating its output is not a review — the user can do that alone.

Load `kotlin-style` first. In an Android / KMM / CMP project load `mobile-development` too.
Their rules are the standard; this skill is the procedure.

Never edit files. Return findings; the main agent or the user decides what to apply.

## 0. Launching a review — for the agent that starts the reviewer

Skip this section if you are the reviewer (your request says so).

The reviewer can also check the change against the task it was meant to do. It must get the task, not the author's
account of the work: the author's reasons would steer the reviewer toward agreeing with them.

The mode comes from the request or the review gate message (`context mode: ask | none | auto`); without one it is `ask`.

- `ask` — steps 1–4 below.
- `none` — no questions, no context; go to step 4 with nothing to send.
- `auto` — no questions. Draft the context as in step 2 from the sources you have: the given sources file (CI), the
  ticket text in the request, or the user's task in this conversation. Skip step 3 and send it with the line
  `Approval: automatic` after `Source:`. No usable source means no context. Add the sent block, unchanged, at the top
  of the report you return, so people see what the reviewer was given.

1. **Ask.** Before launching, ask the user with the tool's question / menu tool when it has one (Claude Code:
   `AskUserQuestion`), otherwise in plain text, and wait for the answer:

   > Pass the task context to the reviewer?
   > 1. No — review the code only
   > 2. Yes — from this conversation
   > 3. Yes — from a ticket (give its link, ID or text)
   > 4. Yes — I will write it

2. **Draft.** For 2–4 write the context in this form and nothing else:

   ```
   TASK CONTEXT
   Source: <ticket ID / link, or "user request, <date>">
   Goal: <one or two sentences: what had to be achieved>
   Requirements:
   1. <one testable requirement per line>
   Constraints: <technical or product limits stated in the task, or "none">
   Acceptance criteria: <stated in the task, or "not stated">
   Out of scope: <stated in the task, or "not stated">
   Attachments: <paths, links, images the reviewer should open, or "none">
   ```

   Take it only from what the user or the ticket said. Leave out everything about the implementation: what was done,
   which files changed, how it works, why a solution was chosen, trade-offs, known gaps, your opinion of the result.
   Do not fill gaps with guesses — write "not stated". Quote the ticket where wording matters.
   Pull request descriptions often explain the implementation; take from them only what states the task.

3. **Approve.** Show the draft to the user exactly as it will be sent, with its attachments, and ask: approve, edit, or
   cancel. Apply edits and show it again until it is approved. Cancel means a review without context.

4. **Send.** Pass the approved text unchanged at the top of the reviewer's request, then the base to compare against.
   Nothing else about the task goes into the request.

5. **Run.** The reviewer must not share your context: it would see your reasons and agree with them.
   Use the first option the tool has:
   - The `code-reviewer` agent installed by mobile-kt (Claude Code: `mobile-kt:code-reviewer`). Its definition fixes the
     model, the read-only tools and the instructions. Send it the `TASK CONTEXT` block (if any) and the base. If the
     request or the review gate message names a model, pass it when the tool allows choosing one per call.
   - Otherwise a fresh general-purpose subagent with this request and nothing else:
     "You are the reviewer. Load the `kotlin-review` skill, skip its section 0, follow sections 1–5. Never edit files."
     followed by the `TASK CONTEXT` block (if any) and the base.
     Run it on the model named in the request or the review gate message, otherwise on the cheapest capable model the
     tool offers (Claude Code: `model: "sonnet"` on the Agent tool). Give it read-only tools where the tool allows.
   - If the tool cannot start subagents, do the review yourself: re-read the changed files from disk as if someone else
     wrote them, and judge them only against the `TASK CONTEXT` and the rules, not against what you intended.
   - Show the user the report exactly as returned, without shortening it, and apply only the findings the user accepts.

Without a user to ask (CI, non-interactive runs) `ask` behaves as `none`.

## 1. Scope

1. Find the base to compare against, in this order: a base given in the request; the merge base with the main branch
   for a branch review (`git merge-base HEAD origin/main`); otherwise `HEAD` (uncommitted work).
2. List changed Kotlin files: `git diff --name-only <base> -- '*.kt' '*.kts'` plus untracked ones
   (`git ls-files --others --exclude-standard -- '*.kt' '*.kts'`).
3. Read every changed file in full, not only the hunks. A hunk out of context hides most bugs.
4. For every changed public function, class or state holder, find its callers and the things it calls
   (search by name) and read enough of them to know how the changed code is used.

When the request contains a `TASK CONTEXT` block, it is the definition of done for this change. Anything else in the
request that explains or justifies the implementation is not evidence; judge the code, not the explanation.
Open the listed attachments.

## 2. Logic pass

Go through the change as its execution goes: entry point → state changes → outputs. For each finding be ready to
describe the concrete input or sequence of events that breaks it. Look for:

**Correctness**
- conditions that are inverted, incomplete or overlap; `when` without a branch for a state that can occur
- null and empty cases; first / last element; values at limits
- state that is not reset between runs, retries or screens; stale values captured in lambdas
- read-modify-write on shared state that is not atomic (`_state.value = _state.value.copy(...)` from several coroutines
  instead of `update { }`)
- duplicated or missing emissions; flows that never complete or complete too early
- equality and hashing of models used as keys

**Coroutines and concurrency**
- work started without an owner (`GlobalScope`, a new `CoroutineScope` nobody cancels), jobs that outlive the screen
- a previous job not cancelled before a new one starts (double refresh, double connect)
- `CancellationException` swallowed (`runCatching`, `catch (e: Throwable)`, `catch (e: Exception)` around suspend calls)
- blocking calls on the main thread; `withContext(Dispatchers.IO)` missing for blocking work or added around main-safe APIs
- timeouts missing on calls to devices, sockets and external SDKs; timeouts that leave the device or connection half-open
- shared mutable state touched from several coroutines without `Mutex` / confinement

**Resources and lifecycle**
- listeners, receivers, subscriptions, connections not released; `callbackFlow` without `awaitClose`
- `suspendCancellableCoroutine` without `invokeOnCancellation` cleanup; partial files or records left after cancel
- `collect` in the wrong lifecycle state; collecting in `init` without a reason

**Errors**
- failures turned into silent no-ops or default values; errors logged and dropped
- result types used for real failures, or exceptions used for expected outcomes (`kotlin-style` → Errors)
- errors mapped in the wrong layer; a user-facing message lost on the way to the UI

**Architecture** (mobile projects, `mobile-development`)
- `Api*` / `*Entity` outside `data`; domain models in composables; UI models in `domain`
- reactive holders inside models; `Flow` for one-shot data
- navigation or `Context` in a ViewModel; business logic in composables
- DI definitions outside `di`; a feature importing another feature

**Compose**
- side effects in composition; `LaunchedEffect` / `remember` keys that restart too often or never
- unstable parameters (`List`, lambdas capturing changing values, the ViewModel) passed down; missing `key` in lazy lists
- state read high in the tree that forces large recompositions

**Task** (only with a `TASK CONTEXT` block)
- every requirement: implemented, partly implemented, or missing — point to the code that does it or should
- behaviour that contradicts a constraint, an acceptance criterion or the out-of-scope list
- behaviour nobody asked for that changes how the app works for the user
- a requirement that is ambiguous in the task and the code picked one reading — name the reading, do not judge it

**Tests**
- critical logic changed without a test, only where a failure would be costly (data loss, money, device state)

## 3. Style pass

detekt reports formatting but cannot rewrite code the way a person would. For every place that breaks `kotlin-style`
or reads badly, write the fragment as it should look:

- group statements into logical blocks with one blank line; separate each UI call in a long composable
- extract long conditions and formulas into named values instead of wrapping lines
- order parameters by dependency and importance; `modifier` first in composables
- name lookups `get/find` + `All?` + entity + preposition; name booleans by what they mean
- restore declaration order; move large inline callbacks into a private inner class or a small DSL
- replace imperative loops and builders with operators where it reads better, and the other way round where a chain hides the logic

If `./gradlew detekt` is available, run it once and use its findings as input: fold each into your own finding with
the proposed rewrite, drop what the style pass already covers, never paste the raw report.

## 4. Self-check before answering

Go through every finding once more and drop or fix it if:

- the `before` block does not itself show the problem (the quoted line already has the type, the name, the `update { }`)
- the scenario cannot happen with the code as it is
- the `after` block breaks `kotlin-style`: it must use `runCatchingSafe` instead of hand-written
  `catch (e: CancellationException)`, `runCatching`, `mapCatching` or `recoverCatching`, `Duration` for time, named literals and `copy` arguments, block bodies,
  one blank line between logical blocks, typed class-level properties
- the `after` block changes behaviour beyond the finding without saying so

## 5. Report

Start with one line: how many files and lines were reviewed, against which base, and whether a task context was given.

With a task context, follow it with a requirements table before the findings:

| # | Requirement | Status | Where |
|---|-------------|--------|-------|
| 1 | <as written in the context> | done / partly / missing / contradicted / unclear | `File.kt:42` |

Then findings, most severe first. Severity:

- **Requirement** — a requirement from `TASK CONTEXT` is missing, partly done or contradicted
- **Bug** — wrong behaviour for a concrete input or sequence
- **Risk** — works now, breaks under a realistic condition (cancellation, concurrency, lifecycle, bad network, device state)
- **Design** — layer or architecture rule broken, makes the next change harder
- **Style** — `kotlin-style` / readability

Each finding:

````
### <Severity>: <one-line claim>
`path/File.kt:123`

<what happens and when — the concrete scenario>

```kotlin
// before
...
// after
...
```
````

Style findings in one function or block may share one finding, but the `before` block still quotes the exact lines and
the claim names exactly what is wrong in them. Never report a style problem for a whole file or for "all functions" without
quoting each place.

Rules for the report:

- Every finding points to a line and is backed by code you read, not by a guess about code you did not open.
  The `before` block quotes that code exactly as it is in the file; if you cannot quote it, drop the finding.
  If you are unsure, say what you would need to check.
- No praise, no summary of what the change does, no restating the diff.
- Nothing found in a category — do not mention the category. Nothing found at all — say so in one line.
- At the end, list what you did not check (files skipped, generated code, tests not run).
