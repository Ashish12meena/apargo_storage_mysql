package com.apargo.services.storage.api.v1.profile;

import com.apargo.services.storage.api.common.Responses;
import com.apargo.services.storage.api.common.dto.response.ApiResponse;
import com.apargo.services.storage.api.security.ProfileImageUserFilter;
import com.apargo.services.storage.application.service.ProfileImageService;
import com.apargo.services.storage.common.constants.ApiPaths;
import com.apargo.services.storage.config.properties.ProfileImageProperties;
import com.apargo.services.storage.domain.profile.ProfileImageId;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;

/**
 * {@code /api/v1/profile-images}: the signed-in user's own profile picture. No organisation or project; the
 * user comes from {@link ProfileImageUserFilter}. Reading is public because an {@code <img>} tag sends no
 * token; the id cannot be guessed.
 */
@RestController
@RequestMapping(ApiPaths.PROFILE_IMAGES)
@Tag(name = "Profile images", description = "The signed-in user's profile picture")
public class ProfileImageController {

    private static final Duration BROWSER_CACHE = Duration.ofDays(1);

    private final ProfileImageService service;
    private final ProfileImageProperties properties;

    public ProfileImageController(ProfileImageService service, ProfileImageProperties properties) {
        this.service = service;
        this.properties = properties;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a profile picture (JPG, PNG or WebP)",
            description = "Not counted against any quota. Send mediaId and url to PUT /api/v1/auth/profile/avatar.")
    public ResponseEntity<ApiResponse<ProfileImageResponse>> upload(
            @RequestAttribute(ProfileImageUserFilter.USER_ID) Long userId,
            @RequestPart("file") MultipartFile file) throws IOException {
        service.checkSize(file.getSize());
        ProfileImageId id = service.upload(userId, file.getBytes());
        String path = ApiPaths.PROFILE_IMAGES + "/" + id.value();
        return Responses.created(URI.create(path), "Profile image uploaded",
                new ProfileImageResponse(id.value(), properties.baseUrl() + path));
    }

    @GetMapping("/{imageId}")
    @Operation(summary = "Show a profile picture (public)")
    public ResponseEntity<Resource> show(@PathVariable String imageId) {
        ProfileImageService.ProfileImage image = service.open(imageId);
        return ResponseEntity.ok()
                // An id never changes its content, so it is its own ETag.
                .eTag("\"" + image.id().random() + "\"")
                .cacheControl(CacheControl.maxAge(BROWSER_CACHE).cachePublic())
                .header(HttpHeaders.CONTENT_TYPE, image.id().contentType())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'")
                .contentLength(image.size())
                .body(new InputStreamResource(image.content()));
    }

    @DeleteMapping("/{imageId}")
    @Operation(summary = "Delete one of the signed-in user's own profile pictures")
    public ResponseEntity<Void> delete(@RequestAttribute(ProfileImageUserFilter.USER_ID) Long userId,
                                       @PathVariable String imageId) {
        service.delete(userId, imageId);
        return Responses.noContent();
    }
}
