package com.buruna.work.domain;

import com.buruna.shared.exception.DomainErrorType;
import com.buruna.shared.exception.DomainException;

public final class TagCategoryAlreadyExistsException extends DomainException {

    public TagCategoryAlreadyExistsException(String name) {
        super(DomainErrorType.CONFLICT, "Já existe uma categoria de tag com o nome " + name);
    }
}
