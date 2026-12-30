package com.buruna.work.domain;

import com.buruna.shared.exception.DomainErrorType;
import com.buruna.shared.exception.DomainException;

public final class TagAlreadyExistsException extends DomainException {

    public TagAlreadyExistsException(String slug) {
        super(DomainErrorType.CONFLICT, "Já existe uma tag com o slug " + slug);
    }
}
