# Imagem do Cloud Run Job buruna-db-backup (#202).
# O pg_dump precisa ser da mesma versão principal do servidor: ao subir o Postgres da VM,
# suba esta tag junto.
FROM postgres:16-alpine

RUN apk add --no-cache age rclone

# o token do R2 só tem acesso aos objetos do bucket: sem isto o rclone tenta criar o bucket e
# leva 403
ENV RCLONE_S3_NO_CHECK_BUCKET=true

COPY backup.sh /usr/local/bin/backup.sh
RUN chmod 755 /usr/local/bin/backup.sh

USER postgres
ENTRYPOINT ["/usr/local/bin/backup.sh"]
