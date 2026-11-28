#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
context="$(awk '/^---$/ && fences < 2 { fences++; next } fences >= 2' "$root/rules/AGENTS.md")"

if [[ "${1:-}" == "--format" && "${2:-}" == "claude" ]]; then
    escaped="$(printf '%s' "$context" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read()))')"
    printf '{"hookSpecificOutput":{"hookEventName":"SessionStart","additionalContext":%s}}\n' "$escaped"
else
    printf '%s\n' "$context"
fi
