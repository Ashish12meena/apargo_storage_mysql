package com.apargo.services.storage.api.v1.media;

import com.apargo.services.storage.api.security.MediaAccessGuard;
import com.apargo.services.storage.api.security.Scope;
import com.apargo.services.storage.api.security.TenantContext;
import com.apargo.services.storage.api.security.TenantPrincipal;
import com.apargo.services.storage.application.port.out.MediaRepositoryPort;
import com.apargo.services.storage.application.port.out.StoragePort;
import com.apargo.services.storage.common.constants.ApiPaths;
import com.apargo.services.storage.domain.exception.MediaNotFoundException;
import com.apargo.services.storage.domain.exception.ServiceBusyException;
import com.apargo.services.storage.domain.media.Media;
import com.apargo.services.storage.domain.media.StorageKey;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Semaphore;
import lombok.extern.slf4j.Slf4j;

/**
 * {@code /api/v1/media/serve/**}: streams files kept by the local provider.
 *
 * <p>FROZEN ROUTE: other services and Meta hold absolute URLs built from this path, so it may never move.
 *
 * <p>Success is the file itself ({@code 200}/{@code 206}/{@code 304}), not the JSON wrapper; errors use the
 * wrapper.
 */
@RestController
@RequestMapping(ApiPaths.MEDIA_SERVE)
@Tag(name = "Media (local serve)", description = "Development-profile file streaming")
@Slf4j
public class MediaServeController {

    /** Bounded concurrency: unlimited streams off one disk is a DoS surface. */
    private static final int MAX_CONCURRENT_STREAMS = 32;
    private static final String STREAM_PERMIT = MediaServeController.class.getName() + ".permit";

    private final StoragePort storage;
    private final MediaRepositoryPort mediaRepository;
    private final MediaAccessGuard guard;
    private final Semaphore streamPermits = new Semaphore(MAX_CONCURRENT_STREAMS);

    public MediaServeController(StoragePort storage, MediaRepositoryPort mediaRepository,
                                MediaAccessGuard guard) {
        this.storage = storage;
        this.mediaRepository = mediaRepository;
        this.guard = guard;
    }

    @GetMapping("/**")
    @Operation(summary = "Stream a stored object (local provider only)")
    public ResponseEntity<Resource> serve(HttpServletRequest request,
                                          @org.springframework.web.bind.annotation.RequestHeader(
                                                  value = HttpHeaders.RANGE, required = false) String rangeHeader,
                                          @org.springframework.web.bind.annotation.RequestHeader(
                                                  value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch)
            throws IOException {

        TenantPrincipal principal = TenantContext.require();
        guard.requireScope(principal, Scope.MEDIA_READ);

        StorageKey key = extractKey(request);

        // A leaked or guessed key finds nothing unless the request is for the owning tenant.
        Media media = mediaRepository.findByStorageKeyForTenant(key, principal.tenant())
                .orElseThrow(() -> new MediaNotFoundException("no media at key for " + principal.tenant()));
        if (!media.isReadable()) {
            throw new MediaNotFoundException("media " + media.id() + " is " + media.status());
        }
        guard.requireKeyOwnership(media, principal);

        StoragePort.StoredObject object = storage.head(key)
                .orElseThrow(() -> new MediaNotFoundException("object missing for media " + media.id()));

        String etag = buildETag(object, media);
        if (etag.equals(ifNoneMatch)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).build();
        }

        if (!streamPermits.tryAcquire()) {
            // 503 + Retry-After in the standard error wrapper, via the handler.
            throw new ServiceBusyException("all " + MAX_CONCURRENT_STREAMS + " stream permits in use");
        }
        // Released when the request is over, not on return: the file is sent after this method.
        RequestContextHolder.currentRequestAttributes().registerDestructionCallback(
                STREAM_PERMIT, streamPermits::release, RequestAttributes.SCOPE_REQUEST);

        // Not audited: a download is a read.
        return rangeHeader == null
                ? full(media, object, etag)
                : partial(media, object, etag, rangeHeader);
    }

    private ResponseEntity<Resource> full(Media media, StoragePort.StoredObject object, String etag) {
        InputStream stream = storage.read(media.storageKey());
        return applyHeaders(ResponseEntity.ok(), media, etag)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .contentLength(object.size().value())
                .body(new InputStreamResource(stream));
    }

    /** HTTP 206. Required for video seeking, and entirely absent before. */
    private ResponseEntity<Resource> partial(Media media, StoragePort.StoredObject object,
                                             String etag, String rangeHeader) {
        long total = object.size().value();
        List<HttpRange> ranges;
        try {
            ranges = HttpRange.parseRanges(rangeHeader);
        } catch (IllegalArgumentException e) {
            return rangeNotSatisfiable(total);
        }
        if (ranges.size() != 1) {
            // Multi-range responses need multipart/byteranges; no client needs it here.
            return full(media, object, etag);
        }
        HttpRange range = ranges.get(0);
        long start = range.getRangeStart(total);
        long end = range.getRangeEnd(total);
        if (start >= total) {
            return rangeNotSatisfiable(total);
        }
        int length = (int) Math.min(end - start + 1, Integer.MAX_VALUE);

        byte[] slice = storage.readRange(media.storageKey(), start, length);
        return applyHeaders(ResponseEntity.status(HttpStatus.PARTIAL_CONTENT), media, etag)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + total)
                .contentLength(slice.length)
                .body(new ByteArrayResource(slice));
    }

    private static ResponseEntity<Resource> rangeNotSatisfiable(long total) {
        return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                .header(HttpHeaders.CONTENT_RANGE, "bytes */" + total).build();
    }

    private String buildETag(StoragePort.StoredObject object, Media media) {
        String raw = object.etag() != null ? object.etag()
                : media.checksum() != null ? media.checksum().sha256Hex()
                : String.valueOf(media.billableSize().value());
        return raw.startsWith("\"") ? raw : "\"" + raw + "\"";
    }

    private ResponseEntity.BodyBuilder applyHeaders(ResponseEntity.BodyBuilder builder, Media media,
                                                    String etag) {
        return builder
                .eTag(etag)
                // private: an intermediate proxy must not cache a tenant's document.
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                // The type found in the bytes at upload, never a guess from the file name.
                .header(HttpHeaders.CONTENT_TYPE, media.contentType().detected())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'")
                // attachment: no uploaded file ever renders inline in a browser
                // origin. This is the practical mitigation for stored XSS.
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(media.originalFilename(), StandardCharsets.UTF_8)
                        .build().toString());
    }

    private StorageKey extractKey(HttpServletRequest request) {
        String path = (String) request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE);
        String prefix = ApiPaths.MEDIA_SERVE + "/";
        String raw = path != null && path.startsWith(prefix) ? path.substring(prefix.length()) : null;
        if (raw == null || raw.isBlank()) {
            throw new MediaNotFoundException("no storage key in serve path");
        }
        try {
            // StorageKey's own constructor rejects traversal sequences.
            return new StorageKey(raw);
        } catch (IllegalArgumentException e) {
            log.warn("rejected serve path: {}", e.getMessage());
            throw new MediaNotFoundException("illegal storage key in serve path");
        }
    }
}
