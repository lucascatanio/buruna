package com.buruna.identity.domain;

import com.buruna.shared.exception.DomainErrorType;
import com.buruna.shared.exception.DomainException;

public final class UserNotPendingException extends DomainException {
    public UserNotPendingException() {
        super(DomainErrorType.CONFLICT, "Este cadastro não está pendente de aprovação");
    }
}
