#!/usr/bin/env python3
"""Connect mobile-kt to a project for one AI tool or for all of them.

  python3 scripts/install.py <tool> [--local | --shared [--ci]] [--project DIR] [--repo OWNER/NAME]

  tool      claude | codex | copilot | gemini | antigravity | all
  --local   only for you: nothing that git tracks is touched (default)
  --shared  for the whole team and CI: writes files meant to be committed
  --ci      with --shared: also adds .github/workflows/mobile-kt-<tool>-review.yml (claude, codex, copilot, gemini)
"""

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

KIT = Path(__file__).resolve().parent.parent
SKILLS = ["kotlin-style", "mobile-development", "mobile-scaffold", "kotlin-review"]
BLOCK_START = "<!-- mobile-kt:start -->"
BLOCK_END = "<!-- mobile-kt:end -->"
GATE = "review-gate.sh"


def main() -> None:
    parser = argparse.ArgumentParser(description="Connect mobile-kt to a project.")
    parser.add_argument("tool", choices=["claude", "codex", "copilot", "gemini", "antigravity", "all"])
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--local", action="store_true")
    mode.add_argument("--shared", action="store_true")
    parser.add_argument("--ci", action="store_true")
    parser.add_argument("--project", default=".")
    parser.add_argument("--repo", default=None, help="GitHub OWNER/NAME of the mobile-kt repository")
    args = parser.parse_args()

    project = Path(args.project).resolve()
    shared = args.shared
    repo = args.repo or repository_of_kit()
    tools = ["claude", "codex", "copilot", "gemini", "antigravity"] if args.tool == "all" else [args.tool]

    for tool in tools:
        print(f"\n== {tool} ({'shared' if shared else 'local'})")
        INSTALLERS[tool](project=project, shared=shared, repo=repo)

        if args.ci:
            install_ci(project=project, tool=tool, shared=shared, repo=repo)

    print("\nDone. Review the changes before committing." if shared else "\nDone.")


def install_claude(project: Path, shared: bool, repo: str) -> None:
    settings = project / ".claude" / ("settings.json" if shared else "settings.local.json")
    data = read_json(settings)

    data.setdefault("extraKnownMarketplaces", {})["mobile-kt"] = {
        "source": {"source": "github", "repo": repo},
    }
    data.setdefault("enabledPlugins", {})["mobile-kt@mobile-kt"] = True

    write_json(settings, data)
    print(f"  {relative(settings, project)}: marketplace mobile-kt, plugin mobile-kt@mobile-kt enabled")
    print("  Each developer: trust the folder, then /plugin install mobile-kt@mobile-kt (Claude Code suggests it).")


def install_codex(project: Path, shared: bool, repo: str) -> None:
    if not shared:
        agents = Path.home() / ".codex" / "agents"
        copy_file(KIT / "adapters/codex/code-reviewer.toml", agents / "code-reviewer.toml")
        print(f"  {agents / 'code-reviewer.toml'}")
        print(f"  Run: codex plugin marketplace add {repo}  then  /plugins → install mobile-kt")
        return

    copy_skills(project / ".agents" / "skills", project)
    copy_file(KIT / "adapters/codex/code-reviewer.toml", project / ".codex/agents/code-reviewer.toml")
    gate = install_gate(project=project, shared=True)
    merge_hooks(
        path=project / ".codex" / "hooks.json",
        event="Stop",
        handler={"type": "command", "command": f"bash {gate} --format codex", "timeout": 30},
        claude_shape=True,
    )
    write_block(project / "AGENTS.md")
    print("  .agents/skills/, .codex/agents/code-reviewer.toml, .codex/hooks.json, AGENTS.md")
    print("  Each developer: trust the project and approve the hook once in /hooks.")


def install_copilot(project: Path, shared: bool, repo: str) -> None:
    if not shared:
        gate = install_gate(project=project, shared=False)
        instructions = Path.home() / ".copilot" / "instructions" / "mobile-kt.instructions.md"
        write_text(instructions, copilot_instructions())
        hooks = Path.home() / ".copilot" / "hooks" / "mobile-kt.json"
        write_json(hooks, copilot_hooks(gate))
        agents = Path.home() / ".copilot" / "agents"
        copy_file(KIT / "adapters/copilot/agents/code-reviewer.agent.md", agents / "code-reviewer.agent.md")
        print(f"  {instructions}, {hooks}, {agents / 'code-reviewer.agent.md'}")
        print(f"  Run: copilot plugin install {repo}   (skills; in VS Code install the same repo as an agent plugin)")
        return

    copy_skills(project / ".agents" / "skills", project)
    gate = install_gate(project=project, shared=True)
    copy_file(KIT / "adapters/copilot/agents/code-reviewer.agent.md", project / ".github/agents/code-reviewer.agent.md")
    write_json(project / ".github/hooks/mobile-kt.json", copilot_hooks(gate))
    write_text(project / ".github/instructions/mobile-kt.instructions.md", copilot_instructions())
    print("  .agents/skills/, .github/agents/, .github/hooks/mobile-kt.json, .github/instructions/")
    print("  The Copilot cloud agent reads agents and hooks from the default branch only.")


def install_gemini(project: Path, shared: bool, repo: str) -> None:
    if not shared:
        print(f"  Run: gemini extensions install https://github.com/{repo}")
        print("  Per project on / off: gemini extensions enable|disable mobile-kt --scope workspace")
        return

    copy_skills(project / ".agents" / "skills", project)
    copy_file(KIT / "agents/code-reviewer.md", project / ".gemini/agents/code-reviewer.md")
    gate = install_gate(project=project, shared=True)
    settings = project / ".gemini" / "settings.json"
    data = read_json(settings)
    groups = data.setdefault("hooks", {}).setdefault("AfterAgent", [])
    command = f"bash {gate} --format gemini"
    if not any(command in json.dumps(group) for group in groups):
        groups.append({"hooks": [{"type": "command", "name": "mobile-kt-review-gate", "command": command}]})
    write_json(settings, data)
    write_block(project / "GEMINI.md")
    print("  .agents/skills/, .gemini/agents/code-reviewer.md, .gemini/settings.json (AfterAgent), GEMINI.md")


def install_antigravity(project: Path, shared: bool, repo: str) -> None:
    gate = install_gate(project=project, shared=shared)
    hooks_path = (project / ".agents" / "hooks.json") if shared else (Path.home() / ".gemini/config/hooks.json")
    data = read_json(hooks_path)
    data["mobile-kt-review-gate"] = {
        "enabled": True,
        "Stop": [{"type": "command", "command": f"bash {gate} --format antigravity", "timeout": 30}],
    }
    write_json(hooks_path, data)

    if not shared:
        print(f"  {hooks_path}")
        print(f"  Run: agy plugin install https://github.com/{repo}")
        return

    copy_skills(project / ".agents" / "skills", project)
    copy_file(KIT / "agents/code-reviewer.md", project / ".agents/agents/code-reviewer.md")
    copy_file(KIT / "rules/AGENTS.md", project / ".agents/rules/mobile-kt.md")
    print("  .agents/skills/, .agents/agents/, .agents/rules/mobile-kt.md, .agents/hooks.json")


def install_ci(project: Path, tool: str, shared: bool, repo: str) -> None:
    template = KIT / "templates" / "ci" / f"{tool}-review.yml"

    if not shared or not template.exists():
        print(f"  --ci skipped: {'needs --shared' if not shared else 'no CI template for ' + tool}")
        return

    workflow = project / ".github" / "workflows" / f"mobile-kt-{tool}-review.yml"
    write_text(workflow, template.read_text().replace("GrishinSergey/mobile-kt", repo))
    print(f"  {relative(workflow, project)}")


def install_gate(project: Path, shared: bool) -> str:
    if shared:
        target = project / ".mobile-kt" / GATE
        copy_file(KIT / "scripts" / GATE, target)
        return f".mobile-kt/{GATE}"

    target = Path.home() / ".mobile-kt" / GATE
    copy_file(KIT / "scripts" / GATE, target)
    return str(target)


def copy_skills(target: Path, project: Path) -> None:
    for skill in SKILLS:
        destination = target / skill
        if destination.exists():
            shutil.rmtree(destination)
        shutil.copytree(KIT / "skills" / skill, destination)
    print(f"  {relative(target, project)}: {', '.join(SKILLS)}")


def copilot_hooks(gate: str) -> dict:
    return {
        "version": 1,
        "hooks": {
            "agentStop": [{"type": "command", "bash": f"bash {gate} --format copilot", "timeoutSec": 30}],
        },
    }


def copilot_instructions() -> str:
    return '---\napplyTo: "**/*.kt,**/*.kts,**/*.gradle.kts"\n---\n\n' + rules_body() + "\n"


def write_block(path: Path) -> None:
    text = path.read_text() if path.exists() else ""
    block = f"{BLOCK_START}\n{rules_body()}\n{BLOCK_END}"
    pattern = re.compile(re.escape(BLOCK_START) + r".*?" + re.escape(BLOCK_END), re.DOTALL)

    if pattern.search(text):
        text = pattern.sub(block, text)
    else:
        text = (text.rstrip() + "\n\n" if text.strip() else "") + block + "\n"

    write_text(path, text)


def rules_body() -> str:
    text = (KIT / "rules" / "AGENTS.md").read_text()
    parts = text.split("---", 2)

    return parts[2].strip() if text.startswith("---") and len(parts) == 3 else text.strip()


def merge_hooks(path: Path, event: str, handler: dict, claude_shape: bool) -> None:
    data = read_json(path)
    groups = data.setdefault("hooks", {}).setdefault(event, [])
    command = handler["command"]

    if not any(command in json.dumps(group) for group in groups):
        groups.append({"hooks": [handler]} if claude_shape else handler)

    write_json(path, data)


def repository_of_kit() -> str:
    try:
        url = subprocess.run(
            ["git", "-C", str(KIT), "remote", "get-url", "origin"],
            capture_output=True,
            text=True,
            check=True,
        ).stdout.strip()
    except (subprocess.CalledProcessError, FileNotFoundError):
        sys.exit("Cannot find the mobile-kt GitHub repository. Pass --repo OWNER/NAME.")

    match = re.search(r"github\.com[:/](.+?)(?:\.git)?$", url)
    if not match:
        sys.exit(f"Remote {url} is not on GitHub. Pass --repo OWNER/NAME.")

    return match.group(1)


def read_json(path: Path) -> dict:
    return json.loads(path.read_text()) if path.exists() and path.read_text().strip() else {}


def write_json(path: Path, data: dict) -> None:
    write_text(path, json.dumps(data, indent=2) + "\n")


def write_text(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)


def copy_file(source: Path, target: Path) -> None:
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, target)
    if target.suffix == ".sh":
        target.chmod(target.stat().st_mode | 0o111)


def relative(path: Path, project: Path) -> str:
    try:
        return str(path.relative_to(project))
    except ValueError:
        return str(path)


INSTALLERS = {
    "claude": install_claude,
    "codex": install_codex,
    "copilot": install_copilot,
    "gemini": install_gemini,
    "antigravity": install_antigravity,
}

if __name__ == "__main__":
    main()
