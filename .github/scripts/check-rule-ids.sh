#!/usr/bin/env bash
# Fails when any tracked file other than Markdown cites a spec rule id or an ADR number.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

pattern='\b(AUTH|CAP|CXL|ERR|NTF|OUT|TIX|EVT|WEB|PLT|OBS)-[0-9]+|ADR ?[0-9]{4}'

if git grep -nE "$pattern" -- ':!*.md'; then
  echo "Rule ids and ADR numbers belong in docs, not in code, config, contracts or scripts." >&2
  exit 1
fi
