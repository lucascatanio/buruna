package com.buruna.shared.source.mangadownloader;

import com.buruna.shared.source.ExternalSourceException;

/** O site só abre num navegador, e a imagem em que a CLI rodou não tem um (só a do Job tem). */
public class BrowserRequiredException extends ExternalSourceException {

    public BrowserRequiredException(String message) {
        super(message);
    }
}
