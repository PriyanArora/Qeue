#!/usr/bin/env bash
# Fails when tracked code, a pom or a config file cites a spec rule id or an ADR number.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

pattern='\b(AUTH|CAP|CXL|ERR|NTF|OUT|TIX|EVT|WEB|PLT|OBS)-[0-9]+|ADR ?[0-9]{4}'

if git grep -nE "$pattern" -- '*.java' '*pom.xml' '*.properties' compose.yaml '*Dockerfile' web-client/nginx.conf \
  'web-client/src/*' ':!web-client/src/lib/api-types.ts'; then
  echo "Rule ids and ADR numbers belong in docs, not in code, poms or config." >&2
  exit 1
fi
