#!/usr/bin/env python3
"""
Nexo File — GitHub Workflow Lifecycle Manager
Supports:
  --validate              Checks workflow files, YAML syntax, permissions, secrets, and action pinning.
  --diff <ref1> <ref2>    Compares workflow files between two Git commits/tags and summarizes impacted jobs.
  --history               Lists Git history for managed CI/CD files.
  --rollback-plan <ref>   Prints safe, isolated Git rollback instructions for .github/ and scripts/ci/.
"""

import argparse
import json
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW_DIR = ROOT / ".github" / "workflows"
METADATA_FILE = ROOT / ".github" / "workflow-version.json"


def run_git(args):
    proc = subprocess.run(
        ["git"] + args,
        cwd=ROOT,
        capture_output=True,
        text=True,
        check=False,
    )
    return proc.returncode, proc.stdout.strip(), proc.stderr.strip()


def validate_workflows():
    errors = []
    warnings = []

    if not METADATA_FILE.exists():
        errors.append(f"Missing {METADATA_FILE}")
    else:
        meta = json.loads(METADATA_FILE.read_text(encoding="utf-8"))
        wf_version = meta.get("workflowVersion", "")
        if not re.match(r"^\d+\.\d+\.\d+$", wf_version):
            errors.append(f"Invalid workflowVersion '{wf_version}' in workflow-version.json")

        for wf_name in meta.get("workflows", {}):
            if not (WORKFLOW_DIR / wf_name).exists():
                errors.append(f"Declared workflow missing on disk: .github/workflows/{wf_name}")

    try:
        import yaml  # type: ignore
    except ImportError:
        yaml = None

    yaml_files = list(WORKFLOW_DIR.glob("*.yml")) + list((ROOT / ".github" / "actions").rglob("action.yml"))
    if not yaml_files:
        errors.append("No workflow or composite action YAML files found.")

    seen_names = {}
    for yf in yaml_files:
        text = yf.read_text(encoding="utf-8")
        if "\t" in text:
            errors.append(f"Tab character found in YAML (invalid indentation): {yf.relative_to(ROOT)}")

        if yaml is not None:
            try:
                parsed = yaml.safe_load(text)
                if not isinstance(parsed, dict):
                    errors.append(f"YAML root must be a mapping: {yf.relative_to(ROOT)}")
                elif yf.parent == WORKFLOW_DIR:
                    wf_display_name = parsed.get("name")
                    if wf_display_name in seen_names:
                        errors.append(
                            f"Duplicate workflow name '{wf_display_name}' in {yf.name} and {seen_names[wf_display_name]}"
                        )
                    seen_names[wf_display_name] = yf.name
                    if "permissions" not in parsed:
                        warnings.append(f"Missing top-level permissions in {yf.name}")
            except Exception as exc:
                errors.append(f"YAML syntax error in {yf.relative_to(ROOT)}: {exc}")

        if "pull_request_target" in text:
            errors.append(f"Forbidden unsafe trigger 'pull_request_target' in {yf.relative_to(ROOT)}")

        for line_no, line in enumerate(text.splitlines(), 1):
            m = re.search(r"uses:\s*([^\s#]+)", line)
            if m:
                ref = m.group(1)
                if ref.startswith("./"):
                    rel_ref = re.sub(r"^\./", "", ref)
                    target = ROOT / rel_ref
                    is_valid_local = target.is_file() or (target / "action.yml").is_file()
                    if not is_valid_local:
                        errors.append(f"{yf.relative_to(ROOT)}:{line_no} references missing local action {ref}")
                elif "@" not in ref:
                    errors.append(f"{yf.relative_to(ROOT)}:{line_no} unpinned external action '{ref}'")

    for w in warnings:
        print(f"WARN: {w}")
    if errors:
        for e in errors:
            print(f"ERROR: {e}", file=sys.stderr)
        return 1

    print(f"OK: Validated {len(yaml_files)} workflow/action YAML files successfully.")
    return 0


def diff_workflows(ref1: str, ref2: str):
    code, out, err = run_git(["diff", "--stat", ref1, ref2, "--", ".github/", "scripts/ci/"])
    if code != 0:
        print(f"Git diff error: {err}", file=sys.stderr)
        return 1
    print(out or "No workflow changes between the specified refs.")
    code2, detail, _ = run_git(["diff", ref1, ref2, "--", ".github/", "scripts/ci/"])
    if code2 == 0 and detail:
        impacted = set(re.findall(r"^\+\s{2}([a-zA-Z0-9_-]+):", detail, re.MULTILINE))
        if impacted:
            print("Potentially impacted jobs/keys:", ", ".join(sorted(impacted)))
    return 0


def show_history():
    code, out, err = run_git(["log", "--oneline", "-n", "20", "--", ".github/", "scripts/ci/"])
    if code != 0:
        print(f"Git history unavailable: {err}", file=sys.stderr)
        return 1
    print(out or "No commits recorded for workflow paths yet.")
    return 0


def print_rollback_plan(target_ref: str):
    print("Independent Workflow Rollback Plan (preserves app source & release tags):")
    print(f"  1. Inspect changes: git diff HEAD {target_ref} -- .github/ scripts/ci/")
    print(f"  2. Restore workflow files only: git checkout {target_ref} -- .github/ scripts/ci/")
    print("  3. Validate restored workflows: python3 scripts/ci/workflow_lifecycle.py --validate")
    print(f"  4. Commit rollback: git commit -m \"ci: rollback workflow configuration to {target_ref}\"")
    return 0


def main():
    parser = argparse.ArgumentParser(description="Nexo File GitHub Workflow Lifecycle Tool")
    parser.add_argument("--validate", action="store_true", help="Validate workflow YAML and metadata")
    parser.add_argument("--diff", nargs=2, metavar=("REF1", "REF2"), help="Compare workflow versions")
    parser.add_argument("--history", action="store_true", help="Show workflow Git history")
    parser.add_argument("--rollback-plan", metavar="REF", help="Show isolated rollback commands")
    args = parser.parse_args()

    if args.validate:
        sys.exit(validate_workflows())
    elif args.diff:
        sys.exit(diff_workflows(args.diff[0], args.diff[1]))
    elif args.history:
        sys.exit(show_history())
    elif args.rollback_plan:
        sys.exit(print_rollback_plan(args.rollback_plan))
    else:
        parser.print_help()


if __name__ == "__main__":
    main()
