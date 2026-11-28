#!/usr/bin/env bash
# Decides whether the amount of Kotlin changed since the last review is large enough to ask for one.
# Usage: review-gate.sh --format claude|codex|copilot|gemini|antigravity|text
# Env:   MOBILE_KT_REVIEW        auto (default) | off
#        MOBILE_KT_REVIEW_LINES  changed lines that trigger a review (default 300)
#        MOBILE_KT_REVIEW_FILES  changed files that trigger a review (default 10)
#        MOBILE_KT_REVIEW_CONTEXT  task context for the reviewer: ask (default) | none | auto
#        MOBILE_KT_REVIEW_MODEL    model for the reviewer subagent (default: the cheapest capable one)

set -euo pipefail

format="text"
if [[ "${1:-}" == "--format" ]]; then
    format="${2:-text}"
fi

input="$(cat || true)"

allow() {
    if [[ "$format" != "text" ]]; then
        echo '{}'
    fi
    exit 0
}

[[ "${MOBILE_KT_REVIEW:-auto}" == "off" ]] && allow

if [[ "$input" == *'"stop_hook_active":true'* || "$input" == *'"stop_hook_active": true'* ]]; then
    allow
fi

git rev-parse --is-inside-work-tree >/dev/null 2>&1 || allow

lines_threshold="${MOBILE_KT_REVIEW_LINES:-300}"
files_threshold="${MOBILE_KT_REVIEW_FILES:-10}"

tracked_lines="$(git diff --numstat HEAD -- '*.kt' '*.kts' 2>/dev/null | awk '{ sum += $1 + $2 } END { print sum + 0 }')"
tracked_files="$(git diff --name-only HEAD -- '*.kt' '*.kts' 2>/dev/null | wc -l | tr -d ' ')"
untracked="$(git ls-files --others --exclude-standard -- '*.kt' '*.kts')"
untracked_files="$(printf '%s' "$untracked" | grep -c . || true)"
untracked_lines=0
if [[ -n "$untracked" ]]; then
    untracked_lines="$(printf '%s\n' "$untracked" | tr '\n' '\0' | xargs -0 cat 2>/dev/null | wc -l | tr -d ' ')"
fi

lines=$((tracked_lines + untracked_lines))
files=$((tracked_files + untracked_files))
head_sha="$(git rev-parse HEAD 2>/dev/null || echo none)"

state_dir="$(git rev-parse --git-dir)/mobile-kt"
state_file="$state_dir/review-gate"
mkdir -p "$state_dir"

baseline_lines=0
baseline_files=0
if [[ -f "$state_file" ]]; then
    read -r saved_sha saved_lines saved_files < "$state_file" || true
    if [[ "${saved_sha:-}" == "$head_sha" ]]; then
        baseline_lines="${saved_lines:-0}"
        baseline_files="${saved_files:-0}"
    fi
fi

new_lines=$((lines - baseline_lines))
new_files=$((files - baseline_files))

if (( new_lines < lines_threshold && new_files < files_threshold )); then
    allow
fi

echo "$head_sha $lines $files" > "$state_file"

context_mode="${MOBILE_KT_REVIEW_CONTEXT:-ask}"
review_model="${MOBILE_KT_REVIEW_MODEL:-cheapest capable}"

reason="Context mode: ${context_mode}. Review model: ${review_model}. About ${new_lines} changed Kotlin lines in ${new_files} files since the last review. Before finishing, load the kotlin-review skill and follow its section 0 for that context mode to review the uncommitted changes against HEAD with the code-reviewer agent (or a fresh subagent where there is none). Show the user the report exactly as returned and ask which findings to apply. Do not apply anything without the user's answer."

json_reason="$(printf '%s' "$reason" | sed 's/\\/\\\\/g; s/"/\\"/g')"

case "$format" in
    claude | codex | copilot) printf '{"decision":"block","reason":"%s"}\n' "$json_reason" ;;
    gemini)                   printf '{"decision":"deny","reason":"%s"}\n' "$json_reason" ;;
    antigravity)              printf '{"decision":"continue","reason":"%s"}\n' "$json_reason" ;;
    *)                        printf 'REVIEW_NEEDED: %s\n' "$reason"; exit 2 ;;
esac
