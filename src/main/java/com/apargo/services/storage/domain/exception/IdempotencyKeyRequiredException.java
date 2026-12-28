package com.apargo.services.storage.domain.exception;

import com.apargo.services.storage.common.error.ErrorCode;

/** A create operation arrived without a usable {@code X-Idempotency-Key}. */
public class IdempotencyKeyRequiredException extends DomainException {

    public IdempotencyKeyRequiredException(String internalMessage) {
        super(ErrorCode.IDEMPOTENCY_KEY_REQUIRED, internalMessage);
    }
}
