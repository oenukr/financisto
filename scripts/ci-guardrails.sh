#!/usr/bin/env bash
set -euo pipefail

usage() {
  echo "Usage: $0 [--staged | <base_ref>]" >&2
  echo "Checks:" >&2
  echo "  - No newly added *.java files or */src/main/res/layout*.xml files" >&2
  echo "  - No edits under app/src/main/assets/database/ unless ALLOW_DB_SCHEMA_CHANGE=true" >&2
  echo "  - Every Gradle module in settings.gradle.kts applies financisto.detekt" >&2
  echo "  - No absolute local paths or OS usernames in added diff lines (suppress per line with guardrail-ignore)" >&2
  echo "Environment:" >&2
  echo "  ALLOW_DB_SCHEMA_CHANGE=true   Allow changes under app/src/main/assets/database/" >&2
  echo "  FORBIDDEN_USERNAMES=a,b       Extra comma-separated usernames to reject" >&2
}

if [[ $# -ne 1 || -z "${1:-}" ]]; then
  usage
  exit 1
fi

ALLOW_DB_SCHEMA_CHANGE="${ALLOW_DB_SCHEMA_CHANGE:-false}"

added_files=()
changed_files=()

if [[ "$1" == "--staged" ]]; then
  SCOPE_LABEL="mode=staged"
  while IFS= read -r file; do
    [[ -n "$file" ]] && added_files+=("$file")
  done < <(git diff --cached --diff-filter=A --name-only)

  while IFS= read -r file; do
    [[ -n "$file" ]] && changed_files+=("$file")
  done < <(git diff --cached --name-only)
else
  BASE_REF="$1"
  SCOPE_LABEL="base=${BASE_REF}"
  while IFS= read -r file; do
    [[ -n "$file" ]] && added_files+=("$file")
  done < <(git diff --diff-filter=A --name-only "$BASE_REF"...HEAD)

  while IFS= read -r file; do
    [[ -n "$file" ]] && changed_files+=("$file")
  done < <(git diff --name-only "$BASE_REF"...HEAD)
fi

java_violations=()
layout_violations=()
db_violations=()

for file in "${added_files[@]+"${added_files[@]}"}"; do
  case "$file" in
    *.java)
      java_violations+=("$file")
      ;;
  esac

  case "$file" in
    */src/main/res/layout/*.xml|*/src/main/res/layout-*/*.xml|src/main/res/layout/*.xml|src/main/res/layout-*/*.xml)
      layout_violations+=("$file")
      ;;
  esac
done

if [[ "$ALLOW_DB_SCHEMA_CHANGE" != "true" ]]; then
  for file in "${changed_files[@]+"${changed_files[@]}"}"; do
    case "$file" in
      app/src/main/assets/database/*)
        db_violations+=("$file")
        ;;
    esac
  done
fi

failed=0

if [[ ${#java_violations[@]} -gt 0 ]]; then
  echo "ERROR: New Java files are forbidden (use Kotlin for all new files):" >&2
  printf '  - %s\n' "${java_violations[@]}" >&2
  failed=1
fi

if [[ ${#layout_violations[@]} -gt 0 ]]; then
  echo "ERROR: New XML layout files are forbidden (use Jetpack Compose for new UI):" >&2
  printf '  - %s\n' "${layout_violations[@]}" >&2
  failed=1
fi

if [[ ${#db_violations[@]} -gt 0 ]]; then
  echo "ERROR: Changes under app/src/main/assets/database/ are forbidden unless ALLOW_DB_SCHEMA_CHANGE=true:" >&2
  printf '  - %s\n' "${db_violations[@]}" >&2
  failed=1
fi

content_violations="$(python3 - "$1" <<'PY'
import os
import pwd
import re
import subprocess
import sys

mode_arg = sys.argv[1]
diff_cmd = ["git", "-c", "core.quotepath=false", "diff", "-U0", "--no-color"]
if mode_arg == "--staged":
    diff_cmd.insert(4, "--cached")
else:
    diff_cmd.append(f"{mode_arg}...HEAD")

diff_bytes = subprocess.check_output(diff_cmd)
diff_text = diff_bytes.decode("utf-8", errors="replace")

repo_root = ""
try:
    repo_root = subprocess.check_output(["git", "rev-parse", "--show-toplevel"]).decode("utf-8", errors="replace").strip()
except subprocess.CalledProcessError:
    repo_root = ""

home_dir = os.environ.get("HOME", "").strip()
literal_paths = []
for p in (home_dir, repo_root):
    p_norm = p.rstrip("/\\")
    if p_norm and len(p_norm) >= 4 and p_norm not in ("/", "/tmp", "/var", "/opt"):
        if p_norm not in literal_paths:
            literal_paths.append(p_norm)

path_patterns = [
    ("absolute-path", re.compile(r"(?<![A-Za-z0-9._-])/(?:Users|home|root|Volumes|mnt)/[A-Za-z0-9._-]+")),
    ("absolute-path", re.compile(r"(?<![A-Za-z0-9._-])/cygdrive/[A-Za-z]/")),
    ("absolute-path", re.compile(r"(?<![A-Za-z0-9._-])[A-Za-z]:\\(?:Users|Program Files|Windows)[^ \t\"'<>|]*")),
    ("absolute-path", re.compile(r"(?<![A-Za-z0-9._-])[A-Za-z]:/Users/[A-Za-z0-9._-]+")),
    ("absolute-path", re.compile(r"(?<![A-Za-z0-9._-])[A-Za-z]:\\[A-Za-z0-9._-]+\\")),
    ("absolute-file-uri", re.compile(r"file:///(?!android_asset/|android_res/)")),
    ("absolute-at-ref", re.compile(r"(?<![A-Za-z0-9._-])@/(?![/*])")),
]

generic_names = {
    "root", "runner", "ubuntu", "debian", "alpine", "ci", "github", "actions",
    "admin", "user", "test", "tester", "nobody", "default", "guest", "docker",
    "build", "gradle", "android", "agent", "worker", "app", "dev", "local",
    "system", "daemon", "vscode", "codespace", "gitpod",
}

usernames = []
for candidate in (pwd.getpwuid(os.getuid()).pw_name, os.environ.get("USER", "")):
    c = candidate.strip()
    if len(c) >= 3 and c.lower() not in generic_names and c.lower() not in {u.lower() for u in usernames}:
        usernames.append(c)

for extra in os.environ.get("FORBIDDEN_USERNAMES", "").split(","):
    e = extra.strip()
    if len(e) >= 2 and e.lower() not in {u.lower() for u in usernames}:
        usernames.append(e)

username_patterns = [
    (u, re.compile(rf"(?i)(?<![A-Za-z0-9]){re.escape(u)}(?![A-Za-z0-9])"))
    for u in usernames
]

hunk_re = re.compile(r"^@@ -\d+(?:,\d+)? \+(\d+)(?:,\d+)? @@")

current_file = None
seen_hunk = False
in_binary = False
current_line = 0
violations = []

for raw_line in diff_text.splitlines():
    if raw_line.startswith("diff --git "):
        current_file = None
        seen_hunk = False
        in_binary = False
        current_line = 0
        continue

    if not seen_hunk:
        if raw_line.startswith("Binary files ") or raw_line == "GIT binary patch":
            in_binary = True
            continue
        if raw_line.startswith("+++ "):
            target = raw_line[4:]
            if target == "/dev/null":
                current_file = None
            elif target.startswith("b/"):
                current_file = target[2:]
            else:
                current_file = target
            continue

    m = hunk_re.match(raw_line)
    if m:
        seen_hunk = True
        current_line = int(m.group(1))
        continue

    if not seen_hunk or in_binary or current_file is None:
        continue

    if raw_line.startswith("+"):
        content = raw_line[1:]
        line_no = current_line
        current_line += 1

        if "guardrail-ignore" in content:
            continue

        if current_file != "scripts/ci-guardrails.sh":
            matched_path = False
            for kind, pat in path_patterns:
                m_path = pat.search(content)
                if m_path:
                    violations.append(f"{current_file}:{line_no}: [{kind}] {m_path.group(0)}")
                    matched_path = True
                    break
            if not matched_path:
                for lit in literal_paths:
                    if lit in content:
                        violations.append(f"{current_file}:{line_no}: [absolute-path] {lit}")
                        break

        for uname, upat in username_patterns:
            if upat.search(content):
                violations.append(f"{current_file}:{line_no}: [username] matched '{uname}'")
                break

if violations:
    print("\n".join(violations))
PY
)"

if [[ -n "$content_violations" ]]; then
  echo "ERROR: Absolute local paths or usernames are forbidden in committed changes (use relative paths; suppress false positives with 'guardrail-ignore'):" >&2
  while IFS= read -r v; do
    [[ -n "$v" ]] && echo "  - $v" >&2
  done <<< "$content_violations"
  failed=1
fi

module_plugin_violations="$(python3 - "$1" <<'PY'
import re
import subprocess
import sys

mode_arg = sys.argv[1]
ref_prefix = ":" if mode_arg == "--staged" else "HEAD:"

def read_repo_file(rel_path: str):
    try:
        raw = subprocess.check_output(
            ["git", "show", f"{ref_prefix}{rel_path}"],
            stderr=subprocess.DEVNULL,
        )
        return raw.decode("utf-8", errors="replace")
    except subprocess.CalledProcessError:
        return None

comment_or_str_re = re.compile(r"\x22(?:\\.|[^\x22\\])*\x22|/\*[\s\S]*?\*/|//[^\n]*")
def strip_comments(text: str) -> str:
    return comment_or_str_re.sub(lambda m: m.group(0) if m.group(0).startswith("\x22") else "", text)

settings_text = read_repo_file("settings.gradle.kts")
if settings_text is not None:
    cleaned_settings = strip_comments(settings_text)
    include_re = re.compile(r"\binclude\s*\(([^)]*)\)", re.DOTALL)
    quoted_mod_re = re.compile(r"[\x22\x27](:[^\x22\x27]+)[\x22\x27]")
    detekt_plugin_re = re.compile(
        r"\balias\s*\(\s*libs\.plugins\.financisto\.detekt\s*\)|\bid\s*\(\s*[\x22\x27]financisto\.detekt[\x22\x27]\s*\)"
    )

    modules = []
    seen = set()
    for m_inc in include_re.finditer(cleaned_settings):
        for m_mod in quoted_mod_re.finditer(m_inc.group(1)):
            mod = m_mod.group(1)
            if mod not in seen:
                seen.add(mod)
                modules.append(mod)

    violations = []
    for mod in modules:
        mod_dir = mod.lstrip(":").replace(":", "/")
        kts_path = f"{mod_dir}/build.gradle.kts"
        groovy_path = f"{mod_dir}/build.gradle"
        build_path = kts_path
        build_text = read_repo_file(kts_path)
        if build_text is None:
            build_path = groovy_path
            build_text = read_repo_file(groovy_path)
        if build_text is None:
            violations.append(f"{mod} (missing {kts_path})")
            continue
        cleaned_build = strip_comments(build_text)
        if not detekt_plugin_re.search(cleaned_build):
            violations.append(
                f"{build_path}: missing financisto.detekt plugin (apply alias(libs.plugins.financisto.detekt))"
            )

    if violations:
        print("\n".join(violations))
PY
)"

if [[ -n "$module_plugin_violations" ]]; then
  echo "ERROR: Every Gradle module in settings.gradle.kts must apply financisto.detekt:" >&2
  while IFS= read -r v; do
    [[ -n "$v" ]] && echo "  - $v" >&2
  done <<< "$module_plugin_violations"
  failed=1
fi

if [[ $failed -ne 0 ]]; then
  exit 1
fi

echo "CI guardrails passed (${SCOPE_LABEL}, added_files=${#added_files[@]}, changed_files=${#changed_files[@]}, allow_db_schema_change=${ALLOW_DB_SCHEMA_CHANGE})."
