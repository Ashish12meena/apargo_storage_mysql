package com.apargo.services.storage.api.v1.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.api.error.GlobalExceptionHandler;
import com.apargo.services.storage.api.security.ApiKeyAuthenticator;
import com.apargo.services.storage.api.security.ProfileImageUserFilter;
import com.apargo.services.storage.api.security.TenantContextFilter;
import com.apargo.services.storage.application.audit.StorageAuditEvents;
import com.apargo.services.storage.application.port.out.RateLimiterPort;
import com.apargo.services.storage.application.service.ProfileImageService;
import com.apargo.services.storage.application.service.ProfileImageSigner;
import com.apargo.services.storage.config.properties.ProfileImageProperties;
import com.apargo.services.storage.config.properties.RateLimitProperties;
import com.apargo.services.storage.config.properties.SecurityProperties;
import com.apargo.services.storage.config.properties.StorageProperties;
import com.apargo.services.storage.infrastructure.inspection.TikaContentInspector;
import com.apargo.services.storage.infrastructure.ratelimit.RateLimitFilter;
import com.apargo.services.storage.infrastructure.storage.local.LocalFileSystemStorageAdapter;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Upload, show and delete through the real filters, type detection and local file storage; settings from application.yml. */
class ProfileImageApiTest {

    private static final String PATH = "/api/v1/profile-images";
    private static final String GATEWAY_KEY = "gateway-test-key-0123456789abcdefghijkl";
    private static final String CONTACT_KEY = "contact-test-key-0123456789abcdefghijkl";

    @TempDir
    Path root;

    private final RateLimiterPort limiter = mock(RateLimiterPort.class);
    private MockMvc mvc;

    @BeforeEach
    void start() throws Exception {
        when(limiter.tryConsume(any(), anyLong(), any()))
                .thenReturn(new RateLimiterPort.Decision(true, 10, 9, Duration.ZERO, false));
        mvc = mvc(Map.of());
    }

    private MockMvc mvc(Map<String, Object> overrides) throws Exception {
        Map<String, Object> env = new HashMap<>(Map.of(
                "LOCAL_STORAGE_ROOT", root.toString(),
                "PROFILE_IMAGE_SECRET", "test-secret-0123456789-0123456789-abc",
                "PROFILE_IMAGE_BASE_URL", "https://api.example.test/",
                "INTERNAL_API_AUTH_ENABLED", "false"));
        env.putAll(overrides);
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("env", env));
        for (PropertySource<?> source : new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"))) {
            environment.getPropertySources().addLast(source);
        }
        Binder binder = Binder.get(environment);
        ProfileImageProperties properties = binder.bind("profile-image", ProfileImageProperties.class).get();
        var storage = new LocalFileSystemStorageAdapter(binder.bind("storage", StorageProperties.class).get());
        var service = new ProfileImageService(storage, new TikaContentInspector(), new ProfileImageSigner(properties), properties);
        var meters = new SimpleMeterRegistry();
        var authenticator = new ApiKeyAuthenticator(binder.bind("security", SecurityProperties.class).get(), meters);
        var errors = new ErrorResponseWriter(new ObjectMapper().findAndRegisterModules());
        return MockMvcBuilders.standaloneSetup(new ProfileImageController(service, properties))
                .setControllerAdvice(new GlobalExceptionHandler(mock(StorageAuditEvents.class)))
                .addFilters(new TenantContextFilter(authenticator, errors, meters),
                        new ProfileImageUserFilter(authenticator, errors),
                        new RateLimitFilter(limiter, binder.bind("rate-limit", RateLimitProperties.class).get(), errors, meters))
                .build();
    }

    private static byte[] image(String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    private static MockMultipartFile file(byte[] bytes) {
        return new MockMultipartFile("file", "me.png", "image/png", bytes);
    }

    private String upload(long userId, byte[] bytes) throws Exception {
        String body = mvc.perform(multipart(PATH).file(file(bytes)).header("X-User-Id", userId))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(body).at("/data/mediaId").asText();
    }

    private List<Path> stored() throws Exception {
        try (var files = Files.walk(root)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }

    @Test
    void anUploadedImageIsShownToAnyoneWithoutHeaders() throws Exception {
        byte[] png = image("png");
        String id = upload(940, png);

        assertThat(id).matches("[0-9a-f]{32}-[0-9a-f]{32}\\.png");
        mvc.perform(get(PATH + "/" + id)).andExpect(status().isOk())
                .andExpect(content().bytes(png))
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", "max-age=86400, public"));
        assertThat(stored()).containsExactly(root.resolve("profile-images").resolve(id));
    }

    @Test
    void theLinkStartsWithTheGatewayAddressAndTheTypeIsTheDetectedOne() throws Exception {
        String body = mvc.perform(multipart(PATH).file(file(image("jpg"))).header("X-User-Id", "940"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var data = new ObjectMapper().readTree(body).get("data");

        assertThat(data.get("mediaId").asText()).endsWith(".jpg");   // sent as image/png
        assertThat(data.get("url").asText())
                .isEqualTo("https://api.example.test" + PATH + "/" + data.get("mediaId").asText());
    }

    @Test
    void onlyTheOwnerCanDeleteAndTwiceIsFine() throws Exception {
        String id = upload(940, image("png"));

        mvc.perform(delete(PATH + "/" + id).header("X-User-Id", "941")).andExpect(status().isNotFound());
        assertThat(stored()).hasSize(1);
        mvc.perform(delete(PATH + "/" + id).header("X-User-Id", "940")).andExpect(status().isNoContent());
        assertThat(stored()).isEmpty();
        mvc.perform(delete(PATH + "/" + id).header("X-User-Id", "940")).andExpect(status().isNoContent());
        mvc.perform(get(PATH + "/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void refusesWhatIsNotAnImageEmptyOrTooLarge() throws Exception {
        byte[] html = "<html><script>alert(1)</script></html>".getBytes();
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script/></svg>".getBytes();
        byte[] large = Arrays.copyOf(image("png"), 2 * 1024 * 1024 + 1);

        for (byte[] bad : List.of(html, svg, image("gif"))) {
            mvc.perform(multipart(PATH).file(file(bad)).header("X-User-Id", "940"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value("CONTENT_TYPE_NOT_ALLOWED"));
        }
        mvc.perform(multipart(PATH).file(file(new byte[0])).header("X-User-Id", "940"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(multipart(PATH).file(file(large)).header("X-User-Id", "940"))
                .andExpect(status().isPayloadTooLarge());
        mvc.perform(multipart(PATH).header("X-User-Id", "940")).andExpect(status().isUnprocessableEntity());
        assertThat(stored()).isEmpty();
    }

    @Test
    void anIdThatIsNotOursReachesNoFile() throws Exception {
        Files.createDirectories(root.resolve("org-5/proj-12"));
        Files.write(root.resolve("org-5/proj-12/a.png"), image("png"));

        for (String id : List.of("a.png", "..", "0".repeat(32) + "-" + "0".repeat(32) + ".svg",
                "0".repeat(32) + "-" + "0".repeat(32) + ".png")) {
            mvc.perform(get(PATH + "/" + id)).andExpect(status().isNotFound());
        }
    }

    @Test
    void writesNeedAUserId() throws Exception {
        mvc.perform(multipart(PATH).file(file(image("png")))).andExpect(status().isBadRequest());
        mvc.perform(multipart(PATH).file(file(image("png"))).header("X-User-Id", "0")).andExpect(status().isBadRequest());
        mvc.perform(delete(PATH + "/x").header("X-User-Id", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void withTheKeyCheckOnWritesNeedAKeyWithTheScopeAndReadsStayPublic() throws Exception {
        String id = upload(940, image("png"));
        mvc = mvc(Map.of("INTERNAL_API_AUTH_ENABLED", "true",
                "INTERNAL_API_KEY_TEMPLATE", "template-test-key-0123456789abcdefghijk",
                "INTERNAL_API_KEY_CHAT", "chat-test-key-0123456789abcdefghijklmno",
                "INTERNAL_API_KEY_ORG", "org-test-key-0123456789abcdefghijklmnop",
                "INTERNAL_API_KEY_CONTACT", CONTACT_KEY,
                "INTERNAL_API_KEY_MESSAGING", "messaging-test-key-0123456789abcdefghij",
                "INTERNAL_API_KEY_GATEWAY", GATEWAY_KEY));

        mvc.perform(get(PATH + "/" + id)).andExpect(status().isOk());
        mvc.perform(multipart(PATH).file(file(image("png"))).header("X-User-Id", "940")).andExpect(status().isUnauthorized());
        mvc.perform(delete(PATH + "/" + id).header("X-User-Id", "940").header("X-Internal-Api-Key", CONTACT_KEY))
                .andExpect(status().isForbidden());
        mvc.perform(delete(PATH + "/" + id).header("X-User-Id", "940").header("X-Internal-Api-Key", GATEWAY_KEY))
                .andExpect(status().isNoContent());
    }

    @Test
    void uploadsAreLimitedPerUserAndReadsAreLeftToTheGateway() throws Exception {
        mvc.perform(get(PATH + "/x")).andExpect(status().isNotFound());
        verifyNoInteractions(limiter);

        upload(940, image("png"));
        verify(limiter).tryConsume(eq("u:940:profile-image-upload-per-user"), eq(1L),
                eq(new RateLimiterPort.Limit(10, 10, Duration.ofHours(1))));
    }

    @Test
    void withoutItsSettingsWritesAnswer503() throws Exception {
        String id = upload(940, image("png"));
        mvc = mvc(Map.of("PROFILE_IMAGE_SECRET", ""));

        mvc.perform(multipart(PATH).file(file(image("png"))).header("X-User-Id", "940")).andExpect(status().isServiceUnavailable());
        mvc.perform(delete(PATH + "/" + id).header("X-User-Id", "940")).andExpect(status().isServiceUnavailable());
        mvc.perform(get(PATH + "/" + id)).andExpect(status().isOk());
    }

    @Test
    void aShortSecretStopsTheStart() {
        assertThatIllegalArgumentException().isThrownBy(() -> new ProfileImageProperties("short", "http://h", 1));
    }
}
