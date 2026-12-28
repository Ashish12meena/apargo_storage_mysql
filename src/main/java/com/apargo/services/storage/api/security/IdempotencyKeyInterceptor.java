package com.apargo.services.storage.api.security;

import com.apargo.services.storage.common.constants.HeaderNames;
import com.apargo.services.storage.config.properties.ApiProperties;
import com.apargo.services.storage.domain.exception.IdempotencyKeyRequiredException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.regex.Pattern;

/**
 * Rejects a {@link RequiresIdempotencyKey} call without a usable {@code X-Idempotency-Key}, before any
 * work or quota reservation. Presence and shape only; {@code IdempotencyGuard} stores the key.
 */
@Component
public class IdempotencyKeyInterceptor implements HandlerInterceptor {

    private static final Pattern VALID_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

    private final ApiProperties properties;

    public IdempotencyKeyInterceptor(ApiProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) {
        if (!(handler instanceof HandlerMethod method) || !method.hasMethodAnnotation(RequiresIdempotencyKey.class)) {
            return true;
        }
        String key = request.getHeader(HeaderNames.IDEMPOTENCY_KEY);
        if (key == null || key.isBlank()) {
            if (properties.idempotencyKeyRequired()) {
                throw new IdempotencyKeyRequiredException("missing " + HeaderNames.IDEMPOTENCY_KEY
                        + " on " + request.getRequestURI());
            }
            return true;
        }
        if (!VALID_KEY.matcher(key).matches()) {
            throw new IdempotencyKeyRequiredException("malformed " + HeaderNames.IDEMPOTENCY_KEY
                    + " on " + request.getRequestURI());
        }
        return true;
    }
}
