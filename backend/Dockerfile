FROM maven:3.9.9-eclipse-temurin-21 AS builder
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -q
COPY src ./src
RUN mvn package -DskipTests -q

# binário do manga-downloader (ADR-54), fixado pela tag; o Dependabot abre PR a cada release
FROM elboletaire/manga-downloader:30.0.1 AS manga-downloader

FROM eclipse-temurin:21-jre-alpine AS runtime
# Piso de versão da JVM: abaixo de 21.0.13.1 ela está exposta ao Java4Shell (CVE-2026-114938,
# execução remota pelo decodificador Base64). Se um cache ou espelho entregar a imagem antiga,
# o build falha em vez de publicar uma JVM vulnerável (#163).
RUN java -version 2>&1 | grep -Eq 'version "21\.0\.(13\.[1-9]|1[4-9]|[2-9][0-9])' \
    || { java -version; echo "JVM abaixo de 21.0.13.1 (Java4Shell, CVE-2026-114938): atualize a imagem base" >&2; exit 1; }
# A imagem base demora a trazer as correções de segurança do Alpine (openssl, busybox, sqlite):
# atualiza os pacotes aqui, em vez de esperar a próxima publicação dela (#229).
RUN apk upgrade --no-cache
# bsdtar (libarchive) extrai os CBR (RAR4 e RAR5) dos capítulos enviados (ADR-48)
RUN apk add --no-cache libarchive-tools
# o serviço usa o binário só para listar uma série na tela de import, sem navegador
COPY --from=manga-downloader /usr/bin/manga-downloader /usr/local/bin/manga-downloader
ENV MANGA_DOWNLOADER_NO_UPDATE_CHECK=1
WORKDIR /app
COPY --from=builder /app/target/*.jar app.jar

# Cloud Run Job de ingest (ADR-48, ADR-54): baixa pelo manga-downloader, inclusive os sites que
# exigem navegador. Chromium com tela virtual, como a imagem :browser do manga-downloader: o
# Cloudflare detecta o modo headless, e o Chromium com janela no Xvfb passa pelos desafios.
FROM runtime AS ingest
RUN apk add --no-cache chromium xvfb font-noto font-noto-cjk
# o Job roda como root, e o Chromium só sobe assim sem o sandbox; a CLI só o desliga sozinha
# quando acha /.dockerenv, que o Cloud Run não tem
ENV BROWSER_NO_SANDBOX=1
COPY ingest-entrypoint.sh /usr/local/bin/ingest-entrypoint.sh
RUN chmod +x /usr/local/bin/ingest-entrypoint.sh
ENTRYPOINT ["/usr/local/bin/ingest-entrypoint.sh"]

# serviço web: o alvo padrão, por ser o último
FROM runtime AS service
# Tetos da memória nativa (#217): sem eles, o code cache vai até 240 MB e o Metaspace não tem
# limite, e a instância de 512 MiB fica perto do estouro. O heap já tem teto (25%).
ENTRYPOINT ["java", "-XX:ReservedCodeCacheSize=96m", "-XX:MaxMetaspaceSize=160m", "-jar", "app.jar"]
