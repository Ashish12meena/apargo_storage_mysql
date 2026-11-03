package com.apargo.services.storage.api.error;

import com.apargo.services.storage.application.audit.StorageAuditEvents;
import com.apargo.services.storage.common.error.ErrorCode;
import com.apargo.services.storage.domain.exception.MediaNotFoundException;
import com.apargo.services.storage.domain.exception.StorageOperationException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Which answers raise {@code API_REQUEST_FAILED}: every 5xx, no 4xx (doc 39). */
class GlobalExceptionHandlerAuditTest {

    private static final String ROUTE = "/api/v1/media/{mediaId}";

    private final StorageAuditEvents audit = mock(StorageAuditEvents.class);
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(audit);

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/media/org-5-secret-key");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, ROUTE);
        return request;
    }

    @Test
    void anUnexpectedFailureIsAuditedWithItsRouteNotItsPath() {
        NullPointerException failure = new NullPointerException();

        assertThat(handler.handleUnexpected(failure, request()).getStatusCode().value()).isEqualTo(500);

        verify(audit).requestFailed(ErrorCode.INTERNAL_ERROR, "GET", ROUTE, 500, failure);
    }

    @Test
    void aDomain5xxIsAudited() {
        StorageOperationException failure = new StorageOperationException("s3", "get", "boom", null);

        assertThat(handler.handleDomain(failure, request()).getStatusCode().value()).isEqualTo(502);

        verify(audit).requestFailed(ErrorCode.STORAGE_UNAVAILABLE, "GET", ROUTE, 502, failure);
    }

    @Test
    void aClientErrorIsNotAudited() {
        handler.handleDomain(new MediaNotFoundException("no such media"), request());

        verify(audit, never()).requestFailed(any(), any(), any(), anyInt(), any());
    }

    @Test
    void anUnmatchedRouteFallsBackToTheUri() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/unknown");
        RuntimeException failure = new RuntimeException();

        handler.handleUnexpected(failure, request);

        verify(audit).requestFailed(ErrorCode.INTERNAL_ERROR, "POST", "/api/v1/unknown", 500, failure);
    }
}
