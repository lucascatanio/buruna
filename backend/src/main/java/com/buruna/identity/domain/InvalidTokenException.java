package com.buruna.identity.domain;

import com.buruna.shared.exception.DomainErrorType;
import com.buruna.shared.exception.DomainException;

public final class InvalidTokenException extends DomainException {
    public InvalidTokenException() {
        super(DomainErrorType.UNAUTHORIZED, "Este link ou sessão não vale mais. Comece de novo.");
    }
}
