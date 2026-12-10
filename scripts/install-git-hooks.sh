#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(git rev-parse --show-toplevel)"
cd "$REPO_ROOT"

SOURCE_HOOK="${REPO_ROOT}/scripts/hooks/pre-commit"
if [[ ! -f "$SOURCE_HOOK" ]]; then
  echo "ERROR: Missing hook script at ${SOURCE_HOOK}" >&2
  exit 1
fi
chmod +x "$SOURCE_HOOK"

HOOKS_DIR="$(git rev-parse --git-path hooks)"
case "$HOOKS_DIR" in
  /*) ;;
  *) HOOKS_DIR="${REPO_ROOT}/${HOOKS_DIR}" ;;
esac

CORE_HOOKS_PATH="$(git config --get core.hooksPath || true)"
if [[ -n "$CORE_HOOKS_PATH" ]]; then
  echo "WARNING: git config core.hooksPath is set to '${CORE_HOOKS_PATH}'; Git will bypass '${HOOKS_DIR}/pre-commit' unless core.hooksPath is unset." >&2
fi

mkdir -p "$HOOKS_DIR"
TARGET_HOOK="${HOOKS_DIR}/pre-commit"

if [[ -L "$TARGET_HOOK" ]]; then
  existing_target="$(readlink "$TARGET_HOOK")"
  if [[ "$existing_target" != "$SOURCE_HOOK" ]]; then
    backup="${TARGET_HOOK}.bak.$(date +%Y%m%d%H%M%S)"
    mv "$TARGET_HOOK" "$backup"
    echo "Backed up existing symlink ${TARGET_HOOK} -> ${backup}"
  fi
elif [[ -e "$TARGET_HOOK" ]]; then
  backup="${TARGET_HOOK}.bak.$(date +%Y%m%d%H%M%S)"
  mv "$TARGET_HOOK" "$backup"
  echo "Backed up existing hook ${TARGET_HOOK} -> ${backup}"
fi

ln -sfn "$SOURCE_HOOK" "$TARGET_HOOK"
echo "Installed pre-commit hook: ${TARGET_HOOK} -> ${SOURCE_HOOK}"
echo "Existing hooks in ${HOOKS_DIR} (such as Graphify post-* hooks) were left untouched."
