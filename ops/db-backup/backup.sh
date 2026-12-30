#!/bin/sh
# Backup do Postgres para o R2, rodado pelo Cloud Run Job buruna-db-backup (#202).
#
# Faz o pg_dump, confere que o arquivo é legível, cifra com age e envia para
# <BACKUP_REMOTE>/daily/AAAA-MM-DD.dump.age. No dia 1 do mês, envia também para monthly/.
# As regras de ciclo de vida do bucket apagam daily/ em 14 dias e monthly/ em 90, e o bucket
# lock impede apagar ou sobrescrever antes disso: rodar de novo no mesmo dia falha no envio.
#
# Variáveis:
#   PGHOST, PGPORT, PGDATABASE, PGUSER, PGPASSWORD  conexão (libpq)
#   AGE_RECIPIENT    chave pública do age (age1...); a privada nunca entra aqui
#   BACKUP_REMOTE    destino do rclone, ex.: r2:buruna-backups
#   RCLONE_CONFIG_R2_*  o remote "r2", configurado por variável de ambiente
set -eu

: "${PGHOST:?defina PGHOST}"
: "${PGDATABASE:?defina PGDATABASE}"
: "${PGUSER:?defina PGUSER}"
: "${PGPASSWORD:?defina PGPASSWORD}"
: "${AGE_RECIPIENT:?defina AGE_RECIPIENT com a chave pública do age}"
: "${BACKUP_REMOTE:?defina BACKUP_REMOTE, ex.: r2:buruna-backups}"

today=$(date -u +%F)
name="$PGDATABASE-$today.dump.age"
dump="/tmp/$PGDATABASE-$today.dump"
trap 'rm -f "$dump" "$dump.age"' EXIT

echo "pg_dump de $PGDATABASE em $PGHOST"
pg_dump --format=custom --compress=9 --file="$dump"

# um dump truncado ou corrompido falha aqui, antes de substituir nada no bucket
pg_restore --list "$dump" > /dev/null
echo "dump legível: $(wc -c < "$dump") bytes"

age --encrypt --recipient "$AGE_RECIPIENT" --output "$dump.age" "$dump"

rclone copyto "$dump.age" "$BACKUP_REMOTE/daily/$name"
echo "enviado: $BACKUP_REMOTE/daily/$name"

# o dia sai de $today, não de outro date: uma execução que cruze a meia-noite não muda de dia
case "$today" in
  *-01) monthly=yes ;;
  *) monthly=no ;;
esac
if [ "$monthly" = yes ]; then
  rclone copyto "$dump.age" "$BACKUP_REMOTE/monthly/$name"
  echo "enviado: $BACKUP_REMOTE/monthly/$name"
fi
