package com.apargo.services.storage.application.audit;

import com.apargo.platform.contract.audit.AuditActorDto;
import com.apargo.platform.contract.audit.AuditChannel;
import com.apargo.platform.contract.audit.AuditErrorCategory;
import com.apargo.platform.contract.audit.AuditEventDto;
import com.apargo.platform.contract.audit.AuditEventStatus;
import com.apargo.platform.contract.audit.AuditEventValidator;
import com.apargo.platform.contract.identity.ActorType;
import com.apargo.services.storage.common.audit.AuditContext;
import com.apargo.services.storage.common.audit.AuditContextProvider;
import com.apargo.services.storage.common.error.ErrorCode;
import com.apargo.services.storage.config.properties.AuditProperties;
import com.apargo.services.storage.domain.exception.StorageOperationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.net.ConnectException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What the audit trail says about a request answered with a 5xx (doc 39). */
class RequestFailedAuditTest {

    private static final String ROUTE = "/api/v1/media/{mediaId}";

    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final AuditContextProvider contextProvider = mock(AuditContextProvider.class);
    private final AuditProperties properties = mock(AuditProperties.class);

    private final StorageAuditEvents audit = new StorageAuditEvents(events, contextProvider, properties);

    @BeforeEach
    void context() {
        when(properties.sourceService()).thenReturn("storage-service");
        when(properties.environment()).thenReturn("development");
        when(contextProvider.current()).thenReturn(new AuditContext(
                AuditActorDto.of(ActorType.SERVICE, "messaging-service"), AuditChannel.API,
                "request-1", "trace-1", null, null));
        when(contextProvider.organizationId()).thenReturn(5L);
        when(contextProvider.projectId()).thenReturn(438L);
    }

    @Test
    void anUnexpectedExceptionNamesItsClassAndTheLineInOurCode() {
        audit.requestFailed(ErrorCode.INTERNAL_ERROR, "POST", ROUTE, 500, thrownHere());

        AuditEventDto event = raisedEvent();
        assertThat(event.eventType()).isEqualTo(StorageAuditEventType.API_REQUEST_FAILED.name());
        assertThat(event.module()).isEqualTo(AuditConstants.MODULE);
        assertThat(event.status()).isEqualTo(AuditEventStatus.FAILURE);
        assertThat(event.orgId()).isEqualTo(5L);
        assertThat(event.projectId()).isEqualTo(438L);
        assertThat(event.traceId()).isEqualTo("trace-1");
        assertThat(event.metadata())
                .containsEntry(AuditConstants.Metadata.HTTP_METHOD, "POST")
                .containsEntry(AuditConstants.Metadata.ROUTE, ROUTE)
                .containsEntry(AuditConstants.Metadata.HTTP_STATUS, 500);
        assertThat(event.error().category()).isEqualTo(AuditErrorCategory.SYSTEM);
        assertThat(event.error().code()).isEqualTo("INTERNAL_ERROR");
        assertThat(event.error().message()).isEqualTo(AuditConstants.Messages.SYSTEM_FAILURE);
        assertThat(event.error().reference()).isEqualTo("trace-1");
        assertThat(event.error().details())
                .containsEntry(AuditConstants.ErrorDetails.EXCEPTION, NullPointerException.class.getName())
                .doesNotContainKey(AuditConstants.ErrorDetails.ROOT_CAUSE);
        assertThat((String) event.error().details().get(AuditConstants.ErrorDetails.ORIGIN))
                .startsWith("RequestFailedAuditTest.thrownHere(RequestFailedAuditTest.java:");
        assertThat(AuditEventValidator.validate(event)).isEmpty();
    }

    @Test
    void theExceptionMessageNeverReachesTheTrail() {
        audit.requestFailed(ErrorCode.INTERNAL_ERROR, "GET", ROUTE, 500,
                new IllegalStateException("object org/5/project/438/secret-key.pdf missing"));

        assertThat(raisedEvent().toString()).doesNotContain("secret-key");
    }

    @Test
    void anObjectStoreFailureIsExternalAndNamesItsRootCause() {
        StorageOperationException failure = new StorageOperationException("s3", "put",
                "put of org/5/key failed", new ConnectException("Connection refused"));

        audit.requestFailed(ErrorCode.STORAGE_UNAVAILABLE, "POST", ROUTE, 502, failure);

        AuditEventDto event = raisedEvent();
        assertThat(event.error().category()).isEqualTo(AuditErrorCategory.EXTERNAL_SERVICE);
        assertThat(event.error().code()).isEqualTo("STORAGE_UNAVAILABLE");
        assertThat(event.error().details())
                .containsEntry(AuditConstants.ErrorDetails.EXCEPTION, StorageOperationException.class.getName())
                .containsEntry(AuditConstants.ErrorDetails.ROOT_CAUSE, ConnectException.class.getName());
        assertThat(event.toString()).doesNotContain("org/5/key");
        assertThat(AuditEventValidator.validate(event)).isEmpty();
    }

    @Test
    void aRequestWithNoTenantIsAPlatformEvent() {
        when(contextProvider.organizationId()).thenReturn(null);
        when(contextProvider.projectId()).thenReturn(null);

        audit.requestFailed(ErrorCode.INTERNAL_ERROR, "GET", "/internal/v1/quota", 500, new RuntimeException());

        AuditEventDto event = raisedEvent();
        assertThat(event.orgId()).isEqualTo(AuditEventDto.PLATFORM_ORG_ID);
        assertThat(event.projectId()).isNull();
        assertThat(AuditEventValidator.validate(event)).isEmpty();
    }

    @Test
    void noFailureStillRaisesAValidEvent() {
        audit.requestFailed(ErrorCode.INTERNAL_ERROR, "GET", ROUTE, 500, null);

        assertThat(AuditEventValidator.validate(raisedEvent())).isEmpty();
    }

    private static NullPointerException thrownHere() {
        try {
            Object nothing = null;
            nothing.hashCode();
            throw new AssertionError("unreachable");
        } catch (NullPointerException e) {
            return e;
        }
    }

    private AuditEventDto raisedEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(events).publishEvent(captor.capture());
        return (AuditEventDto) captor.getValue();
    }
}
