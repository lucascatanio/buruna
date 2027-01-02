import * as pdfjsLib from "pdfjs-dist";
import type {PDFDocumentProxy} from "pdfjs-dist";

pdfjsLib.GlobalWorkerOptions.workerSrc = "/pdf.worker.min.mjs";

// Na abertura, o pdf.js busca o registro de todas as páginas, e num PDF escaneado cada um fica ao
// lado de uma imagem: custa um trecho por página. Com trechos de 128 kB eram uns 25 MB antes da
// primeira página (#254); com 16 kB são uns 3 MB.
const CHUNK_SIZE = 16384;
// esperas antes de repetir um trecho que falhou por causa da rede
const RETRY_DELAYS_MS = [1000, 2000, 4000];

/** Um trecho do PDF não pôde ser baixado. {@code status} é nulo quando nem houve resposta. */
export class PdfRangeError extends Error {
    readonly status: number | null;

    constructor(status: number | null) {
        super(`Falha ao baixar um trecho do PDF (${status === null ? "sem resposta" : `HTTP ${status}`})`);
        this.name = "PdfRangeError";
        this.status = status;
    }

    /** URL assinada vencida: o GCS recusa com 400 ou 403, o que pode acontecer no meio da leitura. */
    get expiredUrl(): boolean {
        return this.status === 400 || this.status === 403;
    }

    /** Falha que pode passar sozinha: queda de rede, excesso de pedidos ou erro do servidor. */
    get transient(): boolean {
        return this.status === null || this.status === 429 || this.status >= 500;
    }
}

interface PdfRange {
    data: Uint8Array;
    /** Tamanho do arquivo inteiro. */
    total: number;
}

// "no-store": com o cache HTTP ligado, o Chrome enfileira os pedidos da mesma URL e baixa um
// trecho por vez, o que na abertura soma uma ida e volta por página do PDF.
async function requestRange(url: string, begin: number, end: number, signal?: AbortSignal): Promise<PdfRange> {
    let response: Response;
    let data: Uint8Array;
    try {
        response = await fetch(url, {headers: {Range: `bytes=${begin}-${end - 1}`}, cache: "no-store", signal});
        data = response.status === 206 ? new Uint8Array(await response.arrayBuffer()) : new Uint8Array();
    } catch {
        throw new PdfRangeError(null);
    }
    const total = Number(response.headers.get("Content-Range")?.split("/")[1]);
    if (response.status !== 206 || !total) throw new PdfRangeError(response.status);
    return {data, total};
}

async function fetchRange(url: string, begin: number, end: number, signal?: AbortSignal): Promise<PdfRange> {
    for (const delay of RETRY_DELAYS_MS) {
        try {
            return await requestRange(url, begin, end, signal);
        } catch (e) {
            if (signal?.aborted || !(e as PdfRangeError).transient) throw e;
            await new Promise((resolve) => setTimeout(resolve, delay));
        }
    }
    return requestRange(url, begin, end, signal);
}

// O pdf.js não tem como receber a falha de um trecho por aqui: a página ficaria esperando para
// sempre. Por isso ela vai para onError.
class RangeTransport extends pdfjsLib.PDFDataRangeTransport {
    private readonly controller = new AbortController();
    private readonly url: string;
    private readonly onError: (e: PdfRangeError) => void;

    constructor(url: string, first: PdfRange, onError: (e: PdfRangeError) => void) {
        super(first.total, first.data);
        this.url = url;
        this.onError = onError;
    }

    override requestDataRange(begin: number, end: number) {
        const {signal} = this.controller;
        fetchRange(this.url, begin, end, signal)
            .then(({data}) => !signal.aborted && this.onDataRange(begin, data))
            .catch((e) => !signal.aborted && this.onError(e));
    }

    override abort() {
        this.controller.abort();
    }
}

/**
 * Abre o PDF baixando só os trechos das páginas que forem renderizadas. Uma falha durante a
 * abertura rejeita a promessa com {@link PdfRangeError}; depois dela, vai para {@code onError}.
 */
export async function openPdf(
    url: string, onError: (e: PdfRangeError, source: PDFDocumentProxy) => void,
): Promise<PDFDocumentProxy> {
    const first = await fetchRange(url, 0, CHUNK_SIZE);
    return new Promise((resolve, reject) => {
        let opened: PDFDocumentProxy | null = null;
        const task = pdfjsLib.getDocument({
            range: new RangeTransport(url, first, (e) => {
                if (opened) {
                    onError(e, opened);
                } else {
                    reject(e);
                    task.destroy();
                }
            }),
            cMapUrl: "/cmaps/",
            cMapPacked: true,
            rangeChunkSize: CHUNK_SIZE,
            // sem isto o pdf.js baixaria o arquivo inteiro em segundo plano, o que custa dados no
            // 4G para quem lê poucas páginas
            disableAutoFetch: true,
            disableStream: true,
            // sem eval/new Function: o CSP não libera 'unsafe-eval'
            isEvalSupported: false,
        });
        task.promise.then((pdf) => {
            opened = pdf;
            resolve(pdf);
        }, reject);
    });
}
