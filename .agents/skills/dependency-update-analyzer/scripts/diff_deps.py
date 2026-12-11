#!/usr/bin/env python3
"""Extract deterministic dependency and version-catalog diffs from Git changesets."""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import tomllib
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any

TOML_GLOB_RE = re.compile(r"(^|/)gradle/[^/]+\.versions\.toml$")
GRADLE_FILE_RE = re.compile(r"(^|/)(?:settings|build)\.gradle\.kts$")
HARDCODED_COORD_RE = re.compile(
    r"""(?<![A-Za-z0-9_./:-])["']([A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+):([^"'\s:$]+)["']"""
)
PLUGIN_VERSION_RE = re.compile(
    r"""\bid\s*\(\s*["']([A-Za-z0-9_.-]+)["']\s*\)\s*version\s*["']([^"'\s]+)["']"""
)


@dataclass(frozen=True)
class DepChange:
    source: str
    kind: str
    alias: str
    coordinate: str
    previous: str
    current: str
    change: str


def run_git(args: list[str], cwd: Path) -> bytes:
    return subprocess.check_output(["git", *args], cwd=cwd)


def git_ref_exists(ref: str, cwd: Path) -> bool:
    result = subprocess.run(
        ["git", "rev-parse", "--verify", "--quiet", ref],
        cwd=cwd,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    return result.returncode == 0


def read_git_object(spec: str, cwd: Path) -> str | None:
    result = subprocess.run(
        ["git", "show", spec],
        cwd=cwd,
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
    )
    if result.returncode != 0:
        return None
    return result.stdout.decode("utf-8", errors="replace")


def read_worktree_file(rel_path: str, cwd: Path) -> str | None:
    target = cwd / rel_path
    if not target.is_file():
        return None
    return target.read_text(encoding="utf-8", errors="replace")


def is_tracked_target(path: str) -> bool:
    return bool(TOML_GLOB_RE.search(path) or GRADLE_FILE_RE.search(path))


def collect_changed_paths(mode: str, base_ref: str | None, commit_sha: str | None, cwd: Path) -> tuple[str | None, str | None, list[str]]:
    has_head = git_ref_exists("HEAD", cwd)

    if mode == "commit":
        assert commit_sha is not None
        parent_ref = f"{commit_sha}^"
        old_ref = parent_ref if git_ref_exists(parent_ref, cwd) else None
        new_ref = commit_sha
        diff_args = (
            ["-c", "core.quotepath=false", "diff-tree", "--no-commit-id", "--name-only", "-r", commit_sha]
            if old_ref is None
            else ["-c", "core.quotepath=false", "diff", "--name-only", old_ref, new_ref]
        )
        raw = run_git(diff_args, cwd).decode("utf-8", errors="replace")
        paths = sorted({p for p in raw.splitlines() if p and is_tracked_target(p)})
        return old_ref, new_ref, paths

    if mode == "base":
        assert base_ref is not None
        merge_base = run_git(["merge-base", base_ref, "HEAD"], cwd).decode("utf-8", errors="replace").strip()
        raw = run_git(["-c", "core.quotepath=false", "diff", "--name-only", merge_base, "HEAD"], cwd).decode(
            "utf-8", errors="replace"
        )
        paths = sorted({p for p in raw.splitlines() if p and is_tracked_target(p)})
        return merge_base, "HEAD", paths

    if mode == "staged":
        old_ref = "HEAD" if has_head else None
        diff_args = ["-c", "core.quotepath=false", "diff", "--cached", "--name-only"]
        raw = run_git(diff_args, cwd).decode("utf-8", errors="replace")
        paths = sorted({p for p in raw.splitlines() if p and is_tracked_target(p)})
        return old_ref, "INDEX", paths

    # Default: worktree vs HEAD (including untracked targets)
    old_ref = "HEAD" if has_head else None
    paths_set: set[str] = set()
    if has_head:
        raw = run_git(["-c", "core.quotepath=false", "diff", "--name-only", "HEAD"], cwd).decode(
            "utf-8", errors="replace"
        )
        paths_set.update(p for p in raw.splitlines() if p and is_tracked_target(p))
    untracked = run_git(["-c", "core.quotepath=false", "ls-files", "--others", "--exclude-standard"], cwd).decode(
        "utf-8", errors="replace"
    )
    paths_set.update(p for p in untracked.splitlines() if p and is_tracked_target(p))
    return old_ref, "WORKTREE", sorted(paths_set)


def load_side_text(side: str | None, rel_path: str, cwd: Path) -> str | None:
    if side is None:
        return None
    if side == "WORKTREE":
        return read_worktree_file(rel_path, cwd)
    if side == "INDEX":
        return read_git_object(f":{rel_path}", cwd)
    return read_git_object(f"{side}:{rel_path}", cwd)


def format_version_value(raw: Any, versions: dict[str, Any], referenced_keys: set[str]) -> str | None:
    if raw is None:
        return None
    if isinstance(raw, str):
        return raw
    if isinstance(raw, dict):
        if "ref" in raw:
            ref_key = str(raw["ref"])
            referenced_keys.add(ref_key)
            if ref_key in versions:
                resolved = versions[ref_key]
                return resolved if isinstance(resolved, str) else json.dumps(resolved, sort_keys=True)
            return f"<missing-ref:{ref_key}>"
        parts = [f"{k}={raw[k]}" for k in ("strictly", "require", "prefer") if k in raw]
        return ", ".join(parts) if parts else json.dumps(raw, sort_keys=True)
    return str(raw)


def parse_version_catalog(text: str | None) -> tuple[dict[str, tuple[str, str, str]], dict[str, str], set[str]]:
    """Return (entries_by_key, raw_versions, referenced_version_keys)."""
    if not text:
        return {}, {}, set()

    data = tomllib.loads(text)
    raw_versions: dict[str, Any] = data.get("versions", {}) or {}
    versions_str: dict[str, str] = {
        k: (v if isinstance(v, str) else json.dumps(v, sort_keys=True))
        for k, v in raw_versions.items()
    }
    referenced_keys: set[str] = set()
    entries: dict[str, tuple[str, str, str]] = {}

    for alias, spec in (data.get("libraries", {}) or {}).items():
        if isinstance(spec, str):
            parts = spec.split(":", 2)
            coord = f"{parts[0]}:{parts[1]}" if len(parts) >= 2 else spec
            ver = parts[2] if len(parts) == 3 else "<bom-managed>"
            entries[f"library:{alias}"] = ("library", coord, ver)
            continue
        if isinstance(spec, dict):
            if "module" in spec:
                coord = str(spec["module"])
            else:
                coord = f"{spec.get('group', '')}:{spec.get('name', '')}".strip(":")
            ver = format_version_value(spec.get("version"), raw_versions, referenced_keys) or "<bom-managed>"
            entries[f"library:{alias}"] = ("library", coord, ver)

    for alias, spec in (data.get("plugins", {}) or {}).items():
        if isinstance(spec, str):
            parts = spec.split(":", 1)
            coord = parts[0]
            ver = parts[1] if len(parts) == 2 else "<unspecified>"
            entries[f"plugin:{alias}"] = ("plugin", coord, ver)
            continue
        if isinstance(spec, dict):
            coord = str(spec.get("id", alias))
            ver = format_version_value(spec.get("version"), raw_versions, referenced_keys) or "<unspecified>"
            entries[f"plugin:{alias}"] = ("plugin", coord, ver)

    return entries, versions_str, referenced_keys


def diff_toml(source: str, old_text: str | None, new_text: str | None) -> list[DepChange]:
    old_entries, old_versions, old_refs = parse_version_catalog(old_text)
    new_entries, new_versions, new_refs = parse_version_catalog(new_text)
    changes: list[DepChange] = []

    for key in sorted(set(old_entries) | set(new_entries)):
        alias = key.split(":", 1)[1]
        old_val = old_entries.get(key)
        new_val = new_entries.get(key)
        if old_val is None and new_val is not None:
            kind, coord, cur_ver = new_val
            changes.append(DepChange(source, kind, alias, coord, "-", cur_ver, "added"))
        elif old_val is not None and new_val is None:
            kind, coord, prev_ver = old_val
            changes.append(DepChange(source, kind, alias, coord, prev_ver, "-", "removed"))
        elif old_val is not None and new_val is not None:
            kind, coord, prev_ver = old_val
            _, new_coord, cur_ver = new_val
            if coord != new_coord or prev_ver != cur_ver:
                coord_display = coord if coord == new_coord else f"{coord} -> {new_coord}"
                changes.append(DepChange(source, kind, alias, coord_display, prev_ver, cur_ver, "updated"))

    # Surface standalone [versions] keys not already bound via version.ref on a library/plugin
    all_refs = old_refs | new_refs
    for ver_key in sorted(set(old_versions) | set(new_versions)):
        if ver_key in all_refs:
            continue
        prev_v = old_versions.get(ver_key)
        cur_v = new_versions.get(ver_key)
        if prev_v is None and cur_v is not None:
            changes.append(DepChange(source, "version", ver_key, f"versions.{ver_key}", "-", cur_v, "added"))
        elif prev_v is not None and cur_v is None:
            changes.append(DepChange(source, "version", ver_key, f"versions.{ver_key}", prev_v, "-", "removed"))
        elif prev_v != cur_v and prev_v is not None and cur_v is not None:
            changes.append(DepChange(source, "version", ver_key, f"versions.{ver_key}", prev_v, cur_v, "updated"))

    return changes


def parse_gradle_coords(text: str | None) -> dict[tuple[str, str], set[str]]:
    """Map (kind, coordinate) -> set of versions found in a build.gradle.kts / settings.gradle.kts."""
    if not text:
        return {}
    found: dict[tuple[str, str], set[str]] = {}
    for line in text.splitlines():
        stripped = line.strip()
        if stripped.startswith("//") or stripped.startswith("/*") or stripped.startswith("*"):
            continue
        for m in HARDCODED_COORD_RE.finditer(line):
            coord, ver = m.group(1), m.group(2)
            found.setdefault(("gradle-coordinate", coord), set()).add(ver)
        for m in PLUGIN_VERSION_RE.finditer(line):
            plugin_id, ver = m.group(1), m.group(2)
            found.setdefault(("gradle-plugin", plugin_id), set()).add(ver)
    return found


def diff_gradle_file(source: str, old_text: str | None, new_text: str | None) -> list[DepChange]:
    old_coords = parse_gradle_coords(old_text)
    new_coords = parse_gradle_coords(new_text)
    changes: list[DepChange] = []

    for key in sorted(set(old_coords) | set(new_coords)):
        kind, coord = key
        old_vers = sorted(old_coords.get(key, set()))
        new_vers = sorted(new_coords.get(key, set()))
        if old_vers == new_vers:
            continue
        prev_s = ", ".join(old_vers) if old_vers else "-"
        cur_s = ", ".join(new_vers) if new_vers else "-"
        if not old_vers:
            change_type = "added"
        elif not new_vers:
            change_type = "removed"
        else:
            change_type = "updated"
        changes.append(DepChange(source, kind, coord, coord, prev_s, cur_s, change_type))

    return changes


def format_markdown(changes: list[DepChange]) -> str:
    if not changes:
        return "No dependency changes found."
    lines = [
        "| Source | Alias / Key | Coordinate | Previous | Current | Change |",
        "| :--- | :--- | :--- | :--- | :--- | :--- |",
    ]
    for c in changes:
        lines.append(
            f"| `{c.source}` | `{c.alias}` | `{c.coordinate}` | `{c.previous}` | `{c.current}` | {c.change} |"
        )
    return "\n".join(lines)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="Extract dependency changes from version catalogs and Gradle scripts.")
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--staged", action="store_true", help="Compare staged index against HEAD")
    group.add_argument("--base", metavar="REF", help="Compare HEAD against merge-base with REF (e.g., origin/main)")
    group.add_argument("--commit", metavar="SHA", help="Compare commit SHA against its parent")
    parser.add_argument("--json", action="store_true", help="Emit JSON instead of a Markdown table")
    parser.add_argument("--repo", default=".", help="Path inside target Git repository (default: .)")
    args = parser.parse_args(argv)

    cwd = Path(args.repo).resolve()
    try:
        repo_root = Path(run_git(["rev-parse", "--show-toplevel"], cwd).decode("utf-8", errors="replace").strip())
    except subprocess.CalledProcessError as exc:
        print(f"ERROR: Not a git repository: {cwd} ({exc})", file=sys.stderr)
        return 1

    if args.staged:
        mode = "staged"
    elif args.base:
        mode = "base"
    elif args.commit:
        mode = "commit"
    else:
        mode = "worktree"

    try:
        old_side, new_side, paths = collect_changed_paths(mode, args.base, args.commit, repo_root)
    except subprocess.CalledProcessError as exc:
        print(f"ERROR: Git diff failed: {exc}", file=sys.stderr)
        return 1

    all_changes: list[DepChange] = []
    for rel_path in paths:
        old_text = load_side_text(old_side, rel_path, repo_root)
        new_text = load_side_text(new_side, rel_path, repo_root)
        if TOML_GLOB_RE.search(rel_path):
            all_changes.extend(diff_toml(rel_path, old_text, new_text))
        elif GRADLE_FILE_RE.search(rel_path):
            all_changes.extend(diff_gradle_file(rel_path, old_text, new_text))

    if args.json:
        print(json.dumps([asdict(c) for c in all_changes], indent=2))
    else:
        print(format_markdown(all_changes))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
