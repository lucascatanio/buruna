package com.buruna.shared.source.mangadownloader;

import com.buruna.shared.source.ExternalSourceException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Roda a CLI do manga-downloader (ADR-54) como processo separado, sem shell: lista uma série
 * ({@code list --json}) ou baixa um capítulo em CBZ. O binário é AGPL e roda sem modificação; o
 * Burūna só lê o que ele grava.
 *
 * <p>A saída vai para arquivos, não para pipes: um processo que escreve muito no stderr não
 * trava esperando alguém ler. Passou do tempo, o processo é morto.
 */
public class MangaDownloaderClient {

    private static final Logger log = LoggerFactory.getLogger(MangaDownloaderClient.class);
    private static final int REASON_LENGTH = 500;
    private static final Pattern ANSI = Pattern.compile("\\u001B\\[[0-9;?]*[A-Za-z]");
    // linhas sem letra nenhuma (vazias, pontos, contadores), barras, porcentagens e os avisos de
    // andamento que a CLI escreve quando a saída não é um terminal
    private static final Pattern PROGRESS = Pattern.compile(
            "^\\P{L}*$|[█░]|\\d%$|^(?i:fetching pages of|downloading|archiving) .*(\\.\\.\\.|…)$");
    private static final Pattern ERROR_LINE = Pattern.compile("(?i)\\b(errors?|warning|failed)\\b");
    private static final String NO_BROWSER = "no Chrome-like browser found";
    // o nome do CBZ é o número do capítulo; a versão de mesmo nome ganha " v2", que não importa aqui
    private static final String FILENAME_TEMPLATE = "{{.Number}}";
    private static final String ALL = "all";

    private final String binary;
    private final ObjectMapper objectMapper;
    private final Duration listTimeout;
    private final Duration downloadTimeout;
    private final int chapterConcurrency;
    private final int pageConcurrency;

    public MangaDownloaderClient(String binary, ObjectMapper objectMapper, Duration listTimeout,
                                 Duration downloadTimeout, int chapterConcurrency, int pageConcurrency) {
        this.binary = binary;
        this.objectMapper = objectMapper;
        this.listTimeout = listTimeout;
        this.downloadTimeout = downloadTimeout;
        this.chapterConcurrency = chapterConcurrency;
        this.pageConcurrency = pageConcurrency;
    }

    /**
     * Lista a série com {@code --language all}, inclusive os capítulos bloqueados. Em alguns sites
     * (mangafire.to) "all" é o mesmo que nenhum filtro e traz só o idioma padrão do site; os outros
     * idiomas que ele oferece vêm em {@link SiteListing#languages()}.
     */
    public SiteListing list(String seriesUrl) {
        return list(seriesUrl, ALL);
    }

    /** Lista a série num idioma, como o site o escreve; vazio lista sem filtro de idioma. */
    public SiteListing list(String seriesUrl, String language) {
        List<String> args = new ArrayList<>(List.of("list", "--json"));
        if (!language.isEmpty()) {
            args.addAll(List.of("--language", language));
        }
        args.addAll(List.of("--", seriesUrl));
        Output output = run(args, listTimeout);
        try {
            SiteListing listing = objectMapper.readValue(output.stdout(), SiteListing.class);
            if (listing.chapters() == null) {
                throw new ExternalSourceException("Listagem do manga-downloader sem capítulos: " + seriesUrl);
            }
            return listing;
        } catch (JacksonException e) {
            throw new ExternalSourceException("Listagem do manga-downloader ilegível: " + seriesUrl, e);
        }
    }

    /**
     * Baixa o capítulo {@code number} em CBZ para {@code directory}, que deve estar vazio, e
     * devolve o arquivo. {@code language} e {@code group} vazios: sem filtro.
     */
    public Path download(String seriesUrl, String number, String language, String group, Path directory) {
        List<String> args = new ArrayList<>(List.of(
                "--output-dir", directory.toString(),
                "--format", "cbz",
                "--filename-template", FILENAME_TEMPLATE,
                "--concurrency", String.valueOf(chapterConcurrency),
                "--concurrency-pages", String.valueOf(pageConcurrency)));
        if (!language.isEmpty()) {
            args.addAll(List.of("--language", language));
        }
        if (!group.isEmpty()) {
            args.addAll(List.of("--scanlator", group));
        }
        // "--" antes dos posicionais: uma URL que comece com "-" não vira flag da CLI
        args.addAll(List.of("--", seriesUrl, number));
        Output output = run(args, downloadTimeout);
        try (Stream<Path> files = Files.list(directory)) {
            List<Path> archives = files.filter(file -> file.getFileName().toString().endsWith(".cbz")).sorted().toList();
            if (archives.isEmpty()) {
                // a CLI sai com 0 quando uma página falha e conta o motivo na própria saída
                String said = reason(output.stdout() + "\n" + output.stderr());
                throw new ExternalSourceException("O manga-downloader não gravou o capítulo " + number + ". "
                        + (said.isEmpty() ? "Ele pode estar bloqueado ou fora do idioma e do grupo pedidos." : said));
            }
            if (archives.size() > 1) {
                log.warn("Capítulo {} de {} veio em {} arquivos; fica o primeiro", number, seriesUrl, archives.size());
            }
            return archives.get(0);
        } catch (IOException e) {
            throw new ExternalSourceException("Não foi possível ler o que o manga-downloader gravou", e);
        }
    }

    private Output run(List<String> args, Duration timeout) {
        List<String> command = new ArrayList<>();
        command.add(binary);
        command.addAll(args);
        Path stdout = null;
        Path stderr = null;
        try {
            stdout = Files.createTempFile("manga-downloader-", ".out");
            stderr = Files.createTempFile("manga-downloader-", ".err");
            ProcessBuilder builder = new ProcessBuilder(command)
                    .redirectOutput(stdout.toFile())
                    .redirectError(stderr.toFile());
            builder.environment().putAll(Map.of("NO_COLOR", "1", "MANGA_DOWNLOADER_NO_UPDATE_CHECK", "1"));
            Process process = builder.start();
            // entrada fechada: uma pergunta da CLI ("baixar tudo?") lê fim de arquivo e recusa
            process.getOutputStream().close();
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new ExternalSourceException("O manga-downloader passou de " + timeout.toMinutes() + " min e foi interrompido.");
            }
            String errors = Files.readString(stderr, StandardCharsets.UTF_8);
            String printed = Files.readString(stdout, StandardCharsets.UTF_8);
            if (process.exitValue() != 0) {
                // a CLI escreve quase todos os erros no stdout; no stderr ficam os de uso e os panics
                String said = reason(errors);
                if (said.isEmpty()) {
                    said = reason(printed);
                }
                String message = "O manga-downloader falhou (código " + process.exitValue() + ")"
                        + (said.isEmpty() ? "." : ": " + said);
                throw errors.contains(NO_BROWSER) || printed.contains(NO_BROWSER)
                        ? new BrowserRequiredException(message)
                        : new ExternalSourceException(message);
            }
            return new Output(printed, errors);
        } catch (IOException e) {
            throw new ExternalSourceException("Não foi possível rodar o manga-downloader.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExternalSourceException("Execução do manga-downloader interrompida", e);
        } finally {
            deleteQuietly(stdout);
            deleteQuietly(stderr);
        }
    }

    // da primeira linha de erro em diante, e não só as marcadas: depois de "Errors fetching chapters:"
    // a CLI lista os erros sem marca nenhuma. Corta o fim, que num erro de uso são 5 KB de ajuda
    private static String reason(String output) {
        List<String> lines = ANSI.matcher(output).replaceAll("").lines() // lines() também quebra no \r
                .map(String::strip)
                .filter(line -> !PROGRESS.matcher(line).find())
                .toList();
        String fromError = lines.stream()
                .dropWhile(line -> !ERROR_LINE.matcher(line).find())
                .collect(Collectors.joining("\n"));
        return fromError.isEmpty() ? tail(String.join("\n", lines)) : head(fromError);
    }

    private static String head(String clean) {
        return clean.length() <= REASON_LENGTH ? clean : clean.substring(0, REASON_LENGTH) + "…";
    }

    // sem linha de erro, o motivo costuma estar no fim
    static String tail(String clean) {
        return clean.length() <= REASON_LENGTH ? clean : "…" + clean.substring(clean.length() - REASON_LENGTH);
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("Não foi possível apagar {}", file, e);
        }
    }

    private record Output(String stdout, String stderr) {
    }
}
