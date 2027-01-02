import {useCallback, useEffect, useLayoutEffect, useRef, useState, type ReactNode, type RefObject} from "react";
import type {PDFDocumentProxy, PDFPageProxy, RenderTask} from "pdfjs-dist";
import {openPdf, PdfRangeError} from "@/lib/pdfDocument";
import {Loading} from "@/components/Loading";
import {
    ArrowLeft,
    ChevronLeft,
    ChevronRight,
    AlignJustify,
    BookOpen,
    SlidersHorizontal,
    X,
    Loader2,
} from "lucide-react";

type ReadMode = "paged" | "scroll";

// intervalo mínimo entre duas recargas: se a URL nova falhar logo em seguida, o problema
// não é expiração e insistir só repetiria o erro
const RELOAD_COOLDOWN_MS = 60 * 1000;

// leitor modo página a página

interface PageJump {
    page: number;
    v: number;
}

interface PagedReaderProps {
    pdf: PDFDocumentProxy;
    initialPage: number;
    brightness: number;
    contrast: number;
    onPageChange: (p: number) => void;
    onComplete?: () => void;
    pageJump?: PageJump | null;
}

function PagedReader({pdf, initialPage, brightness, contrast, onPageChange, onComplete, pageJump}: PagedReaderProps) {
    const canvasRef = useRef<HTMLCanvasElement>(null);
    const renderTaskRef = useRef<RenderTask | null>(null);
    const [currentPage, setCurrentPage] = useState(initialPage);
    const [rendering, setRendering] = useState(false);
    const touchStartX = useRef<number | null>(null);

    const renderSeqRef = useRef(0);

    const renderPage = useCallback(async (pageNum: number) => {
        if (!canvasRef.current) return;
        // O pdf.js não aceita dois render() no mesmo canvas ao mesmo tempo: o segundo
        // redimensiona o canvas no meio do primeiro e a página sai girada/espelhada.
        // Cada chamada leva um número; só a mais recente desenha, e só depois que a
        // renderização anterior terminou de cancelar.
        const seq = ++renderSeqRef.current;
        setRendering(true);
        try {
            const page = await pdf.getPage(pageNum);
            const previous = renderTaskRef.current;
            if (previous) {
                previous.cancel();
                await previous.promise.catch(() => undefined);
            }
            if (seq !== renderSeqRef.current || !canvasRef.current) return;
            const container = canvasRef.current.parentElement!;
            const containerWidth = container.clientWidth;
            const dpr = Math.min(window.devicePixelRatio || 1, 3);
            const viewport = page.getViewport({scale: 1});
            const scale = containerWidth / viewport.width;
            const renderViewport = page.getViewport({scale: Math.max(scale, 1.5) * dpr});
            const displayViewport = page.getViewport({scale: scale});

            const canvas = canvasRef.current;
            canvas.width = renderViewport.width;
            canvas.height = renderViewport.height;
            canvas.style.width = `${displayViewport.width}px`;
            canvas.style.height = `${displayViewport.height}px`;

            const ctx = canvas.getContext("2d")!;
            const task = page.render({canvasContext: ctx, viewport: renderViewport});
            renderTaskRef.current = task;
            await task.promise;
        } catch (e: any) {
            if (e?.name !== "RenderingCancelledException") {
                console.error("Render error:", e);
            }
        } finally {
            if (seq === renderSeqRef.current) setRendering(false);
        }
    }, [pdf]);

    useEffect(() => {
        renderPage(currentPage);
        onPageChange(currentPage);
    }, [currentPage, renderPage, onPageChange]);

    function goTo(page: number) {
        const clamped = Math.max(1, Math.min(pdf.numPages, page));
        setCurrentPage(clamped);
    }

    function tryAdvance() {
        if (currentPage >= pdf.numPages) {
            onComplete?.();
        } else {
            goTo(currentPage + 1);
        }
    }

    useEffect(() => {
        if (pageJump != null) {
            const clamped = Math.max(1, Math.min(pdf.numPages, pageJump.page));
            setCurrentPage(clamped);
        }
    }, [pageJump, pdf.numPages]);

    // swipe mobile
    function handleTouchStart(e: React.TouchEvent) {
        touchStartX.current = e.touches[0].clientX;
    }

    function handleTouchEnd(e: React.TouchEvent) {
        if (touchStartX.current === null) return;
        const dx = e.changedTouches[0].clientX - touchStartX.current;
        if (Math.abs(dx) > 50) {
            if (dx < 0) tryAdvance();
            else goTo(currentPage - 1);
        }
        touchStartX.current = null;
    }

    useEffect(() => {
        function handleKey(e: KeyboardEvent) {
            if (e.key === "ArrowRight" || e.key === "ArrowDown") tryAdvance();
            if (e.key === "ArrowLeft" || e.key === "ArrowUp") goTo(currentPage - 1);
        }

        window.addEventListener("keydown", handleKey);
        return () => window.removeEventListener("keydown", handleKey);
    }, [currentPage]);

    return (
        <div className="flex-1 flex flex-col overflow-hidden">
            <div
                className="flex-1 flex items-center justify-center overflow-auto px-2 py-2"
                onTouchStart={handleTouchStart}
                onTouchEnd={handleTouchEnd}
            >
                <div className="relative w-full max-w-3xl">
                    {rendering && (
                        <div className="absolute inset-0 flex items-center justify-center z-10">
                            <Loader2 className="w-8 h-8 animate-spin text-white/60"/>
                        </div>
                    )}
                    <canvas
                        ref={canvasRef}
                        className="w-full h-auto block"
                        style={{
                            filter: `brightness(${brightness}%) contrast(${contrast}%)`,
                            opacity: rendering ? 0.4 : 1,
                            transition: "opacity 0.15s",
                        }}
                    />
                </div>
            </div>

            <div className="flex items-center justify-center gap-4 py-3 bg-black/40 backdrop-blur-sm shrink-0">
                <button
                    className="flex size-11 items-center justify-center rounded-sm hover:bg-paper/10 disabled:opacity-30 transition-colors"
                    onClick={() => goTo(currentPage - 1)}
                    disabled={currentPage <= 1}
                    aria-label="Página anterior"
                >
                    <ChevronLeft className="w-6 h-6 text-white"/>
                </button>
                <span className="min-w-[80px] text-center font-mono text-sm text-paper">
                    {currentPage} / {pdf.numPages}
                </span>
                <button
                    className="flex size-11 items-center justify-center rounded-sm hover:bg-paper/10 transition-colors"
                    onClick={tryAdvance}
                    aria-label="Próxima página"
                >
                    <ChevronRight className="w-6 h-6 text-white"/>
                </button>
            </div>
        </div>
    );
}

// leitor modo scroll contínuo

interface ScrollPageProps {
    pdf: PDFDocumentProxy;
    pageNum: number;
    // quem rola: as margens dos observers só valem em relação a ele, não à janela
    scrollRef: RefObject<HTMLDivElement | null>;
    // altura/largura reservada até a proporção real da página ser conhecida
    placeholderRatio: number;
    brightness: number;
    contrast: number;
    onVisibleChange: (pageNum: number, visible: boolean) => void;
}

function ScrollPage({pdf, pageNum, scrollRef, placeholderRatio, brightness, contrast, onVisibleChange}: ScrollPageProps) {
    const containerRef = useRef<HTMLDivElement>(null);
    const canvasRef = useRef<HTMLCanvasElement>(null);
    const [ratio, setRatio] = useState(placeholderRatio);

    // Só as páginas próximas da tela ficam desenhadas: um canvas chega a mais de 100 MB no
    // celular, e guardar todas as já lidas derruba a aba.
    useEffect(() => {
        const el = containerRef.current;
        const canvas = canvasRef.current;
        if (!el || !canvas) return;

        let near = false;
        let measured = false;
        let page: PDFPageProxy | null = null;
        let task: RenderTask | null = null;

        async function draw() {
            try {
                page = await pdf.getPage(pageNum);
                // saiu de perto durante a espera, ou outra chamada já está desenhando
                if (!near || task || !el || !canvas) return;
                const dpr = Math.min(window.devicePixelRatio || 1, 3);
                const viewport = page.getViewport({scale: 1});
                const scale = (el.clientWidth || 700) / viewport.width;
                const renderViewport = page.getViewport({scale: Math.max(scale, 1.5) * dpr});
                measured = true;
                setRatio(viewport.height / viewport.width);
                canvas.width = renderViewport.width;
                canvas.height = renderViewport.height;
                task = page.render({canvasContext: canvas.getContext("2d")!, viewport: renderViewport});
                await task.promise;
            } catch (e) {
                if ((e as Error).name !== "RenderingCancelledException") {
                    console.error(`Erro ao renderizar página ${pageNum}:`, e);
                }
            }
        }

        function release() {
            near = false;
            task?.cancel();
            task = null;
            canvas!.width = 0;
            canvas!.height = 0;
            page?.cleanup();
        }

        const nearObserver = new IntersectionObserver(
            (entries) => {
                if (!entries[entries.length - 1].isIntersecting) return release();
                near = true;
                // acima da tela, a primeira medida muda a altura e empurraria a leitura
                if (measured) draw();
            },
            {root: scrollRef.current, rootMargin: "300px 0px"}
        );
        nearObserver.observe(el);

        const aheadObserver = new IntersectionObserver(
            (entries) => {
                if (!entries[entries.length - 1].isIntersecting) return;
                // este aviso pode chegar antes do nearObserver: a ordem entre observers não é garantida
                near = true;
                draw();
            },
            {root: scrollRef.current, rootMargin: "0px 0px 300px"}
        );
        aheadObserver.observe(el);

        const visibleObserver = new IntersectionObserver(
            (entries) => {
                onVisibleChange(pageNum, entries[entries.length - 1].intersectionRatio >= 0.5);
            },
            {threshold: 0.5}
        );
        visibleObserver.observe(el);

        return () => {
            nearObserver.disconnect();
            aheadObserver.disconnect();
            visibleObserver.disconnect();
            release();
        };
    }, [pdf, pageNum, scrollRef, onVisibleChange]);

    // A altura fica reservada mesmo sem desenho. Sem isso, todas as páginas vazias caberiam na
    // tela ao mesmo tempo e seriam renderizadas (e baixadas) de uma vez.
    return (
        <div
            ref={containerRef}
            className="w-full max-w-3xl mx-auto mb-1"
            style={{aspectRatio: `1 / ${ratio}`}}
        >
            <canvas
                ref={canvasRef}
                className="w-full h-auto block"
                style={{filter: `brightness(${brightness}%) contrast(${contrast}%)`}}
            />
        </div>
    );
}

interface ScrollReaderProps {
    pdf: PDFDocumentProxy;
    initialPage: number;
    loadingLabel: string;
    brightness: number;
    contrast: number;
    onPageChange: (p: number) => void;
    onComplete?: () => void;
    pageJump?: PageJump | null;
}

function ScrollReader({pdf, initialPage, loadingLabel, brightness, contrast, onPageChange, onComplete, pageJump}: ScrollReaderProps) {
    const pages = Array.from({length: pdf.numPages}, (_, i) => i + 1);
    const scrollRef = useRef<HTMLDivElement>(null);
    const pageRefs = useRef<(HTMLDivElement | null)[]>([]);
    const currentPageRef = useRef(initialPage);
    const visiblePagesRef = useRef(new Set<number>());
    const endRef = useRef<HTMLDivElement>(null);
    const endVisibleRef = useRef(false);
    const lastPageSeenRef = useRef(false);
    const [placeholderRatio, setPlaceholderRatio] = useState<number | null>(null);

    useEffect(() => {
        let cancelled = false;
        pdf.getPage(1)
            .then((page) => {
                const viewport = page.getViewport({scale: 1});
                if (!cancelled) setPlaceholderRatio(viewport.height / viewport.width);
            })
            .catch(() => {
                // sem a proporção real, assume A4 retrato
                if (!cancelled) setPlaceholderRatio(Math.SQRT2);
            });
        return () => {
            cancelled = true;
        };
    }, [pdf]);

    // O fim só vale depois que a última página foi vista. Os dois avisos vêm de observers
    // diferentes, em qualquer ordem, então a condição é conferida na chegada de cada um.
    const completeAtEnd = useCallback(() => {
        if (endVisibleRef.current && lastPageSeenRef.current) onComplete?.();
    }, [onComplete]);

    const handleVisibleChange = useCallback((pageNum: number, visible: boolean) => {
        const visiblePages = visiblePagesRef.current;
        if (visible) visiblePages.add(pageNum);
        else visiblePages.delete(pageNum);

        // no celular cabem duas ou mais páginas: a atual é a de cima
        const topPage = Math.min(...visiblePages);
        if (visiblePages.size > 0 && topPage !== currentPageRef.current) {
            currentPageRef.current = topPage;
            onPageChange(topPage);
        }
        if (visible && pageNum === pdf.numPages) {
            lastPageSeenRef.current = true;
            completeAtEnd();
        }
    }, [pdf.numPages, onPageChange, completeAtEnd]);

    // Antes de a tela aparecer e de as páginas avisarem qual está visível; senão a primeira
    // página passaria por atual e trocar de modo logo em seguida perderia o lugar.
    useLayoutEffect(() => {
        if (placeholderRatio == null || initialPage <= 1) return;
        pageRefs.current[initialPage - 1]?.scrollIntoView({behavior: "instant"});
    }, [initialPage, placeholderRatio]);

    // jump to page from slider/input
    useEffect(() => {
        if (pageJump != null) {
            const el = pageRefs.current[pageJump.page - 1];
            // sem animação: ela desenharia as páginas do caminho, e a altura real delas tiraria
            // o destino do lugar
            if (el) el.scrollIntoView({behavior: "instant"});
        }
    }, [pageJump]);

    // completion: sentinel at bottom becomes visible after last page
    useEffect(() => {
        const el = endRef.current;
        if (!el) return;
        const observer = new IntersectionObserver(
            (entries) => {
                endVisibleRef.current = entries[entries.length - 1].isIntersecting;
                completeAtEnd();
            },
            {threshold: 1.0}
        );
        observer.observe(el);
        return () => observer.disconnect();
        // placeholderRatio: o sentinela só existe depois que a proporção é conhecida
    }, [completeAtEnd, placeholderRatio]);

    if (placeholderRatio == null) {
        return (
            <div className="flex-1 flex items-center justify-center">
                <Loading className="text-paper" label={loadingLabel}/>
            </div>
        );
    }

    return (
        <div ref={scrollRef} className="flex-1 overflow-y-auto px-2 py-2">
            {pages.map((pageNum) => (
                <div key={pageNum} ref={(el) => {
                    pageRefs.current[pageNum - 1] = el;
                }}>
                    <ScrollPage
                        pdf={pdf}
                        pageNum={pageNum}
                        scrollRef={scrollRef}
                        placeholderRatio={placeholderRatio}
                        brightness={brightness}
                        contrast={contrast}
                        onVisibleChange={handleVisibleChange}
                    />
                </div>
            ))}
            <div ref={endRef} className="h-px"/>
        </div>
    );
}
export interface PdfDocumentReaderProps {
    /** URL assinada para abrir o documento. */
    initialUrl: string;
    /** Pede uma URL nova quando a atual vence no meio da leitura. */
    fetchFreshUrl: () => Promise<string>;
    initialPage: number;
    /** Nome da obra, no botão de voltar. */
    title?: string;
    /** Selo ao lado do título ("VOL. 03"). */
    badge?: string;
    /** "Carregando volume", "Carregando livro". */
    loadingLabel: string;
    onPageChange: (page: number, total: number) => void;
    onComplete: (total: number) => void;
    onBack: () => void;
    /** Tela exibida depois da última página. */
    completion?: ReactNode;
}

/**
 * Leitor de PDF com pdf.js, página a página ou em rolagem. Baixa só os trechos das páginas
 * renderizadas e reabre o documento na página atual quando a URL assinada vence. Quem usa
 * cuida do progresso (onPageChange) e do que acontece no fim.
 */
export function PdfDocumentReader({
    initialUrl, fetchFreshUrl, initialPage: startPage, title, badge, loadingLabel,
    onPageChange, onComplete, onBack, completion,
}: PdfDocumentReaderProps) {
    const [pdf, setPdf] = useState<PDFDocumentProxy | null>(null);
    const [loadError, setLoadError] = useState<string | null>(null);

    const [mode, setMode] = useState<ReadMode>("paged");
    const [currentPage, setCurrentPage] = useState(startPage);
    const [initialPage, setInitialPage] = useState(startPage);

    const [showControls, setShowControls] = useState(true);
    const [showSettings, setShowSettings] = useState(false);
    const [brightness, setBrightness] = useState(100);
    const [contrast, setContrast] = useState(100);

    const [showCompletion, setShowCompletion] = useState(false);
    const [pageJump, setPageJump] = useState<PageJump | null>(null);
    const [pageInputValue, setPageInputValue] = useState(String(startPage));
    const [pageInputFocused, setPageInputFocused] = useState(false);

    const controlsTimer = useRef<ReturnType<typeof setTimeout> | null>(null);

    // Recarga do documento quando a URL assinada vence no meio da leitura. docVersion
    // remonta o leitor na página atual com o documento novo.
    const [docVersion, setDocVersion] = useState(0);
    const pdfRef = useRef<PDFDocumentProxy | null>(null);
    const currentPageRef = useRef(startPage);
    const reloadingRef = useRef(false);
    const lastReloadAtRef = useRef(0);

    // callbacks de quem usa, sem remontar os leitores quando mudam de identidade
    const callbacksRef = useRef({onPageChange, onComplete, fetchFreshUrl});
    useEffect(() => {
        callbacksRef.current = {onPageChange, onComplete, fetchFreshUrl};
    });

    // keep input in sync with current page when not typing
    useEffect(() => {
        if (!pageInputFocused) setPageInputValue(String(currentPage));
    }, [currentPage, pageInputFocused]);

    useEffect(() => {
        currentPageRef.current = currentPage;
        if (pdf) callbacksRef.current.onPageChange(currentPage, pdf.numPages);
    }, [currentPage, pdf]);

    useEffect(() => () => {
        pdfRef.current?.destroy();
    }, []);

    const handleRangeError = useCallback(async function onRangeError(e: PdfRangeError, source: PDFDocumentProxy) {
        // erro de um documento que já foi trocado: a recarga já aconteceu
        if (source !== pdfRef.current || reloadingRef.current) return;
        // a rede não voltou, ou a URL recém-gerada também falhou: não insiste em laço
        if (!e.expiredUrl || Date.now() - lastReloadAtRef.current < RELOAD_COOLDOWN_MS) {
            setLoadError("Não foi possível continuar carregando o arquivo. Feche o leitor e abra de novo.");
            return;
        }
        reloadingRef.current = true;
        lastReloadAtRef.current = Date.now();
        try {
            const doc = await openPdf(await callbacksRef.current.fetchFreshUrl(), onRangeError);
            const previous = pdfRef.current;
            pdfRef.current = doc;
            setInitialPage(currentPageRef.current);
            // o leitor remontado aplicaria de novo o último salto e voltaria àquela página
            setPageJump(null);
            setPdf(doc);
            setDocVersion(v => v + 1);
            previous?.destroy();
        } catch {
            setLoadError("Erro ao carregar o PDF.");
        } finally {
            reloadingRef.current = false;
        }
    }, []);

    useEffect(() => {
        let cancelled = false;

        async function open() {
            let doc: PDFDocumentProxy;
            try {
                doc = await openPdf(initialUrl, handleRangeError);
            } catch (e) {
                // URL vencida antes do previsto (veio de cache): pede uma nova, uma vez
                if (!(e instanceof PdfRangeError && e.expiredUrl)) throw e;
                doc = await openPdf(await callbacksRef.current.fetchFreshUrl(), handleRangeError);
            }
            if (cancelled) {
                doc.destroy();
                return;
            }
            pdfRef.current = doc;
            setPdf(doc);
        }

        open().catch(() => {
            if (!cancelled) setLoadError("Erro ao carregar o PDF.");
        });
        return () => {
            cancelled = true;
        };
    }, [initialUrl, handleRangeError]);

    // controles desaparecem após 3s sem interação
    function showControlsTemporarily() {
        setShowControls(true);
        if (controlsTimer.current) clearTimeout(controlsTimer.current);
        controlsTimer.current = setTimeout(() => setShowControls(false), 3000);
    }

    function toggleControls() {
        if (showControls) {
            setShowControls(false);
            if (controlsTimer.current) clearTimeout(controlsTimer.current);
        } else {
            showControlsTemporarily();
        }
    }

    const handleComplete = useCallback(() => {
        setShowCompletion(true);
        if (pdfRef.current) callbacksRef.current.onComplete(pdfRef.current.numPages);
    }, []);

    function toggleMode() {
        // o outro leitor monta do zero: começa na página atual, sem repetir o último salto
        setInitialPage(currentPage);
        setPageJump(null);
        setMode(m => m === "paged" ? "scroll" : "paged");
    }

    function handlePageJump(page: number) {
        if (!pdf) return;
        const clamped = Math.max(1, Math.min(pdf.numPages, page));
        setPageJump(prev => ({page: clamped, v: (prev?.v ?? 0) + 1}));
    }

    function handlePageInputConfirm() {
        const page = parseInt(pageInputValue, 10);
        if (!isNaN(page)) handlePageJump(page);
    }

    if (loadError) {
        return (
            <div className="fixed inset-0 bg-black flex items-center justify-center z-50">
                <div className="flex flex-col items-center gap-4 text-center px-6">
                    <p className="text-paper/80">{loadError}</p>
                    <button
                        className="min-h-11 px-3 text-sm text-paper/60 underline underline-offset-4 hover:text-paper"
                        onClick={onBack}
                    >
                        Voltar
                    </button>
                </div>
            </div>
        );
    }

    if (!pdf) {
        return (
            <div className="fixed inset-0 bg-black flex items-center justify-center z-50">
                <Loading className="text-paper" label={loadingLabel}/>
            </div>
        );
    }

    return (
        <div
            className="fixed inset-0 bg-[#111] flex flex-col z-50 select-none"
            onClick={toggleControls}
        >

            {/* Navbar overlay — absolute so it never occupies space in the flex flow */}
            <div className="absolute top-0 left-0 right-0 z-10 pointer-events-none">
                <div
                    className={`
                        flex flex-col
                        bg-ink/85 backdrop-blur-sm border-b border-paper/10
                        transition-all duration-200
                        ${showControls ? "opacity-100 pointer-events-auto" : "opacity-0 pointer-events-none"}
                    `}
                    onClick={(e) => e.stopPropagation()}
                >
                    {/* row 1: back + mode/settings */}
                    <div className="flex items-center justify-between px-3 py-2">
                        <button
                            className="flex min-h-11 min-w-0 items-center gap-2.5 px-1.5 text-paper/85 transition-colors hover:text-paper"
                            onClick={onBack}
                            aria-label={`Voltar${title ? ` para ${title}` : ""}`}
                        >
                            <ArrowLeft className="size-5 shrink-0"/>
                            <span className="truncate text-sm font-medium max-w-[45vw] sm:max-w-[320px]">
                                {title ?? "Voltar"}
                            </span>
                            {badge && (
                                <span className="shrink-0 font-mono text-xs text-paper/50">{badge}</span>
                            )}
                        </button>

                        <div className="flex items-center gap-1">
                            <button
                                className="flex size-11 items-center justify-center rounded-sm text-paper/70 transition-colors hover:bg-paper/10 hover:text-paper"
                                aria-label={mode === "paged" ? "Mudar para scroll contínuo" : "Mudar para página a página"}
                                title={mode === "paged" ? "Mudar para scroll contínuo" : "Mudar para página a página"}
                                onClick={toggleMode}
                            >
                                {mode === "paged"
                                    ? <AlignJustify className="w-5 h-5"/>
                                    : <BookOpen className="w-5 h-5"/>
                                }
                            </button>

                            <button
                                className={`flex size-11 items-center justify-center rounded-sm transition-colors hover:bg-paper/10 ${showSettings ? "bg-paper/10 text-paper" : "text-paper/70 hover:text-paper"}`}
                                aria-label="Ajustes de imagem"
                                aria-expanded={showSettings}
                                onClick={() => setShowSettings(s => !s)}
                            >
                                <SlidersHorizontal className="w-5 h-5"/>
                            </button>
                        </div>
                    </div>

                    {/* row 2: page slider + numeric input */}
                    <div className="flex items-center gap-2 px-4 pb-2.5">
                        <input
                            type="range"
                            aria-label="Página"
                            min={1}
                            max={pdf.numPages}
                            value={currentPage}
                            onChange={(e) => handlePageJump(Number(e.target.value))}
                            className="flex-1 accent-shu cursor-pointer"
                        />
                        <div className="flex items-center gap-1 shrink-0">
                            <input
                                type="number"
                                min={1}
                                max={pdf.numPages}
                                value={pageInputValue}
                                onChange={(e) => setPageInputValue(e.target.value)}
                                onFocus={() => setPageInputFocused(true)}
                                onBlur={() => { setPageInputFocused(false); handlePageInputConfirm(); }}
                                onKeyDown={(e) => { if (e.key === "Enter") { handlePageInputConfirm(); (e.target as HTMLInputElement).blur(); } }}
                                aria-label="Ir para a página"
                                className="w-12 rounded-sm bg-paper/10 px-1 py-1 text-center font-mono text-xs text-paper focus:bg-paper/20 focus:outline-none"
                            />
                            <span className="font-mono text-xs text-paper/40">/ {pdf.numPages}</span>
                        </div>
                    </div>
                </div>

                {showSettings && (
                    <div
                        className={`
                            bg-ink/90 backdrop-blur-sm border-b border-paper/10 px-4 py-3 space-y-3
                            transition-all duration-200
                            ${showControls ? "opacity-100 pointer-events-auto" : "opacity-0 pointer-events-none"}
                        `}
                        onClick={(e) => e.stopPropagation()}
                    >
                        <div className="flex items-center justify-between">
                            <span className="font-mono text-[11px] uppercase tracking-widest text-paper/60">Ajustes de imagem</span>
                            <button aria-label="Fechar ajustes" className="flex size-9 items-center justify-center" onClick={() => setShowSettings(false)}>
                                <X className="size-4 text-paper/40 transition-colors hover:text-paper"/>
                            </button>
                        </div>
                        <div className="grid grid-cols-2 gap-4">
                            <label className="space-y-1.5">
                                <span className="font-mono text-xs text-paper/60">Brilho {brightness}%</span>
                                <input
                                    type="range" min={30} max={200} value={brightness}
                                    onChange={(e) => setBrightness(Number(e.target.value))}
                                    className="w-full accent-white"
                                />
                            </label>
                            <label className="space-y-1.5">
                                <span className="font-mono text-xs text-paper/60">Contraste {contrast}%</span>
                                <input
                                    type="range" min={30} max={200} value={contrast}
                                    onChange={(e) => setContrast(Number(e.target.value))}
                                    className="w-full accent-white"
                                />
                            </label>
                        </div>
                    </div>
                )}
            </div>

            {mode === "paged" ? (
                <PagedReader
                    key={docVersion}
                    pdf={pdf}
                    initialPage={initialPage}
                    brightness={brightness}
                    contrast={contrast}
                    onPageChange={setCurrentPage}
                    onComplete={handleComplete}
                    pageJump={pageJump}
                />
            ) : (
                <ScrollReader
                    key={docVersion}
                    pdf={pdf}
                    initialPage={initialPage}
                    loadingLabel={loadingLabel}
                    brightness={brightness}
                    contrast={contrast}
                    onPageChange={setCurrentPage}
                    onComplete={handleComplete}
                    pageJump={pageJump}
                />
            )}

            <div
                aria-hidden="true"
                className="pointer-events-none absolute inset-x-0 bottom-0 z-10 h-0.5 bg-paper/10"
            >
                <div className="h-full bg-shu transition-[width] duration-200" style={{width: `${(currentPage / pdf.numPages) * 100}%`}}/>
            </div>

            {showCompletion && completion}
        </div>
    );
}
