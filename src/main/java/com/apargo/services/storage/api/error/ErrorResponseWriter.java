package com.apargo.services.storage.api.error;

import com.apargo.services.storage.api.common.dto.response.ApiResponse;
import com.apargo.services.storage.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Writes the standard error wrapper from outside the Spring dispatcher: a filter rejects a request before
 * {@code @RestControllerAdvice} can see it. The HTTP status comes from the {@link ErrorCode}.
 *
 * <p>Clears only the body buffer, never the headers: {@code Retry-After}, {@code X-RateLimit-*} and
 * {@code X-Request-Id} are set before this runs and must survive.
 */
@Component
public class ErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public ErrorResponseWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code)
            throws IOException {
        write(request, response, code, code.defaultMessage());
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code, String message)
            throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.resetBuffer();
        response.setStatus(code.httpStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ApiResponse<Void> body = ApiResponse.error(code.httpStatus(), code.name(), message,
                List.of(), request.getRequestURI());
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
