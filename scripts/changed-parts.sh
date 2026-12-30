#!/usr/bin/env bash
# Quais partes do projeto mudaram entre a base e o HEAD, para o CI e o deploy rodarem só o
# necessário. Escreve backend, frontend e db_backup (true ou false) no formato do $GITHUB_OUTPUT.
# Na dúvida (base vazia, zerada ou fora do histórico, erro do git), responde true.
#
# No CI: scripts/changed-parts.sh "$BASE_SHA" .github/workflows/<workflow que chamou>
# Local: scripts/changed-parts.sh origin/dev .github/workflows/ci.yml
set -euo pipefail

BASE="${1:-}"
WORKFLOW="${2:?uso: changed-parts.sh <base> <workflow>}"

# 0: nada mudou nos caminhos. Qualquer outro código, inclusive erro do git, conta como mudança
unchanged() {
    git diff --quiet "$BASE" HEAD -- "$@"
}

part() {
    local name="$1" dir="$2"
    # o workflow entra um de cada vez: mexer no ci.yml não publica nada, e vice-versa
    if [[ "$known_base" == true ]] && unchanged "$dir" scripts/changed-parts.sh "$WORKFLOW"; then
        echo "$name=false"
    else
        echo "$name=true"
    fi
}

cd "$(git rev-parse --show-toplevel)"

known_base=false
if git merge-base --is-ancestor "$BASE" HEAD 2>/dev/null; then
    known_base=true
fi

part backend backend
part frontend frontend
part db_backup ops/db-backup
