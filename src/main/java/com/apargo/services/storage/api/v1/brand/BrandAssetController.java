package com.apargo.services.storage.api.v1.brand;

import com.apargo.services.storage.api.common.Responses;
import com.apargo.services.storage.api.common.dto.response.ApiResponse;
import com.apargo.services.storage.api.security.BrandAssetOrgFilter;
import com.apargo.services.storage.application.service.BrandAssetService;
import com.apargo.services.storage.common.constants.ApiPaths;
import com.apargo.services.storage.config.properties.BrandAssetProperties;
import com.apargo.services.storage.domain.brand.BrandAssetId;
import com.apargo.services.storage.domain.brand.BrandAssetType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;

/**
 * The logo, favicon and similar images of an organisation, or of the platform. Upload and delete are organisation
 * or system scope, without a project ({@link BrandAssetOrgFilter}); the gateway checks the permission. Reading has its own path and is public: the
 * sign-in page and {@code <img>} tags send no token, and the id cannot be guessed.
 */
@RestController
@Tag(name = "Brand images", description = "An organisation's logo and favicon")
public class BrandAssetController {

    private static final Duration BROWSER_CACHE = Duration.ofDays(1);

    private final BrandAssetService service;
    private final BrandAssetProperties properties;

    public BrandAssetController(BrandAssetService service, BrandAssetProperties properties) {
        this.service = service;
        this.properties = properties;
    }

    @PostMapping(path = {ApiPaths.ORG_BRAND_ASSETS, ApiPaths.SYSTEM_BRAND_ASSETS},
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a brand image",
            description = "Not counted against any quota. Send url to PUT /api/v1/organizations/branding, or to "
                    + "PUT /api/v1/system/branding/platform for the platform's own images.")
    public ResponseEntity<ApiResponse<BrandAssetResponse>> upload(
            @RequestAttribute(BrandAssetOrgFilter.ORG_ID) Long orgId,
            @RequestParam("type") BrandAssetType type,
            @RequestPart("file") MultipartFile file) throws IOException {
        service.checkSize(type, file.getSize());
        BrandAssetId id = service.upload(orgId, type, file.getBytes());
        String path = ApiPaths.BRAND_ASSETS + "/" + id.value();
        return Responses.created(URI.create(path), "Brand image uploaded",
                new BrandAssetResponse(id.value(), properties.baseUrl() + path));
    }

    @GetMapping(ApiPaths.BRAND_ASSETS + "/{assetId}")
    @Operation(summary = "Show a brand image (public)")
    public ResponseEntity<Resource> show(@PathVariable String assetId) {
        BrandAssetService.BrandAsset asset = service.open(assetId);
        return ResponseEntity.ok()
                // An id never changes its content, so it is its own ETag.
                .eTag("\"" + asset.id().random() + "\"")
                .cacheControl(CacheControl.maxAge(BROWSER_CACHE).cachePublic())
                .header(HttpHeaders.CONTENT_TYPE, asset.id().contentType())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'")
                .contentLength(asset.size())
                .body(new InputStreamResource(asset.content()));
    }

    @DeleteMapping({ApiPaths.ORG_BRAND_ASSETS + "/{assetId}", ApiPaths.SYSTEM_BRAND_ASSETS + "/{assetId}"})
    @Operation(summary = "Delete one of the organisation's (or the platform's) own brand images")
    public ResponseEntity<Void> delete(@RequestAttribute(BrandAssetOrgFilter.ORG_ID) Long orgId,
                                       @PathVariable String assetId) {
        service.delete(orgId, assetId);
        return Responses.noContent();
    }
}
