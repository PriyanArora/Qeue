#!/usr/bin/env bash
# Fails when a tracked Java file or pom cites a spec rule id or an ADR number.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

pattern='\b(AUTH|CAP|CXL|ERR|NTF|OUT|TIX|EVT|WEB|PLT|OBS)-[0-9]+|ADR ?[0-9]{4}'

if git grep -nE "$pattern" -- '*.java' '*pom.xml'; then
  echo "Rule ids and ADR numbers belong in docs, not in code or poms." >&2
  exit 1
fi
