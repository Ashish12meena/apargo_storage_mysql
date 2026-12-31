package com.apargo.services.storage.api.v1.brand;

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
import com.apargo.services.storage.api.security.BrandAssetOrgFilter;
import com.apargo.services.storage.api.security.TenantContextFilter;
import com.apargo.services.storage.application.audit.StorageAuditEvents;
import com.apargo.services.storage.application.port.out.RateLimiterPort;
import com.apargo.services.storage.application.service.BrandAssetService;
import com.apargo.services.storage.application.service.BrandAssetSigner;
import com.apargo.services.storage.config.properties.BrandAssetProperties;
import com.apargo.services.storage.config.properties.RateLimitProperties;
import com.apargo.services.storage.config.properties.SecurityProperties;
import com.apargo.services.storage.config.properties.StorageProperties;
import com.apargo.services.storage.infrastructure.inspection.TikaContentInspector;
import com.apargo.services.storage.infrastructure.ratelimit.RateLimitFilter;
import com.apargo.services.storage.infrastructure.storage.local.LocalFileSystemStorageAdapter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Upload, show and delete through the real filters, type detection and local file storage; settings from application.yml. */
class BrandAssetApiTest {

    private static final String ORG_PATH = "/api/v1/org/brand-assets";
    private static final String SYSTEM_PATH = "/api/v1/system/brand-assets";
    private static final String PUBLIC_PATH = "/api/v1/brand-assets";
    private static final String GATEWAY_KEY = "gateway-test-key-0123456789abcdefghijkl";
    private static final String CONTACT_KEY = "contact-test-key-0123456789abcdefghijkl";

    @TempDir
    Path root;

    private final RateLimiterPort limiter = mock(RateLimiterPort.class);
    private MockMvc mvc;

    @BeforeEach
    void start() throws Exception {
        when(limiter.tryConsume(any(), anyLong(), any()))
                .thenReturn(new RateLimiterPort.Decision(true, 20, 19, Duration.ZERO, false));
        mvc = mvc(Map.of());
    }

    /** Only the profile picture settings are set: brand images use them too. */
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
        BrandAssetProperties properties = binder.bind("brand-asset", BrandAssetProperties.class).get();
        var storage = new LocalFileSystemStorageAdapter(binder.bind("storage", StorageProperties.class).get());
        var service = new BrandAssetService(storage, new TikaContentInspector(), new BrandAssetSigner(properties), properties);
        var meters = new SimpleMeterRegistry();
        var authenticator = new ApiKeyAuthenticator(binder.bind("security", SecurityProperties.class).get(), meters);
        var errors = new ErrorResponseWriter(new ObjectMapper().findAndRegisterModules());
        return MockMvcBuilders.standaloneSetup(new BrandAssetController(service, properties))
                .setControllerAdvice(new GlobalExceptionHandler(mock(StorageAuditEvents.class)))
                .addFilters(new TenantContextFilter(authenticator, errors, meters),
                        new BrandAssetOrgFilter(authenticator, errors),
                        new RateLimitFilter(limiter, binder.bind("rate-limit", RateLimitProperties.class).get(), errors, meters))
                .build();
    }

    private static byte[] image(String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    /** An .ico file holding one PNG, as favicon generators write it. */
    private static byte[] ico() throws Exception {
        byte[] png = image("png");
        return ByteBuffer.allocate(22 + png.length).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 0).putShort((short) 1).putShort((short) 1)
                .put((byte) 8).put((byte) 8).put((byte) 0).put((byte) 0)
                .putShort((short) 1).putShort((short) 32).putInt(png.length).putInt(22)
                .put(png).array();
    }

    private ResultActions post(long orgId, String type, byte[] bytes) throws Exception {
        return mvc.perform(multipart(ORG_PATH).file(new MockMultipartFile("file", "logo.png", "image/png", bytes))
                .param("type", type).header("X-Org-Id", orgId));
    }

    private JsonNode upload(long orgId, String type, byte[] bytes) throws Exception {
        String body = post(orgId, type, bytes).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(body).get("data");
    }

    private List<Path> stored() throws Exception {
        try (var files = Files.walk(root)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }

    @Test
    void anUploadedLogoIsShownToAnyoneWithoutHeaders() throws Exception {
        byte[] png = image("png");
        JsonNode data = upload(5, "LOGO", png);
        String id = data.get("mediaId").asText();

        assertThat(id).matches("[0-9a-f]{32}-[0-9a-f]{32}\\.png");
        assertThat(data.get("url").asText()).isEqualTo("https://api.example.test" + PUBLIC_PATH + "/" + id);
        mvc.perform(get(PUBLIC_PATH + "/" + id)).andExpect(status().isOk())
                .andExpect(content().bytes(png))
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", "max-age=86400, public"));
        assertThat(stored()).containsExactly(root.resolve("brand-assets").resolve(id));
    }

    @Test
    void aFaviconMayBeAnIcoFile() throws Exception {
        byte[] ico = ico();
        String id = upload(5, "FAVICON", ico).get("mediaId").asText();

        assertThat(id).endsWith(".ico");
        mvc.perform(get(PUBLIC_PATH + "/" + id)).andExpect(status().isOk())
                .andExpect(content().bytes(ico))
                .andExpect(header().string("Content-Type", "image/vnd.microsoft.icon"));
    }

    @Test
    void eachTypeHasItsOwnFormats() throws Exception {
        byte[] html = "<html><script>alert(1)</script></html>".getBytes();
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script/></svg>".getBytes();

        for (byte[] bad : List.of(html, svg, image("gif"), ico())) {
            post(5, "LOGO", bad).andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value("CONTENT_TYPE_NOT_ALLOWED"));
        }
        post(5, "FAVICON", image("jpg")).andExpect(status().isUnsupportedMediaType());
        assertThat(stored()).isEmpty();
        upload(5, "LOGO_DARK", image("jpg"));
        upload(5, "FAVICON", image("png"));
    }

    @Test
    void eachTypeHasItsOwnSize() throws Exception {
        byte[] over200Kb = Arrays.copyOf(image("png"), 200 * 1024 + 1);

        post(5, "FAVICON", over200Kb).andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("MEDIA_TOO_LARGE"));
        post(5, "LOGO", Arrays.copyOf(image("png"), 1024 * 1024 + 1)).andExpect(status().isPayloadTooLarge());
        post(5, "LOGO", new byte[0]).andExpect(status().isUnprocessableEntity());
        assertThat(stored()).isEmpty();
        upload(5, "LOGO", over200Kb);
    }

    @Test
    void anUnknownOrMissingTypeIs422() throws Exception {
        post(5, "HOLIDAY_PHOTO", image("png")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value("type"));
        mvc.perform(multipart(ORG_PATH).file(new MockMultipartFile("file", image("png"))).header("X-Org-Id", "5"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(multipart(ORG_PATH).param("type", "LOGO").header("X-Org-Id", "5"))
                .andExpect(status().isUnprocessableEntity());
        assertThat(stored()).isEmpty();
    }

    @Test
    void onlyTheOwningOrganisationCanDeleteAndTwiceIsFine() throws Exception {
        String id = upload(5, "LOGO", image("png")).get("mediaId").asText();

        mvc.perform(delete(ORG_PATH + "/" + id).header("X-Org-Id", "6")).andExpect(status().isNotFound());
        assertThat(stored()).hasSize(1);
        mvc.perform(delete(ORG_PATH + "/" + id).header("X-Org-Id", "5")).andExpect(status().isNoContent());
        assertThat(stored()).isEmpty();
        mvc.perform(delete(ORG_PATH + "/" + id).header("X-Org-Id", "5")).andExpect(status().isNoContent());
        mvc.perform(get(PUBLIC_PATH + "/" + id)).andExpect(status().isNotFound());
    }

    private ResultActions postPlatform(String type, byte[] bytes) throws Exception {
        return mvc.perform(multipart(SYSTEM_PATH).file(new MockMultipartFile("file", "logo.png", "image/png", bytes))
                .param("type", type));
    }

    @Test
    void thePlatformHasItsOwnImagesWithoutAnOrganisation() throws Exception {
        byte[] png = image("png");
        JsonNode data = new ObjectMapper().readTree(postPlatform("LOGO", png).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("data");
        String id = data.get("mediaId").asText();

        assertThat(data.get("url").asText()).isEqualTo("https://api.example.test" + PUBLIC_PATH + "/" + id);
        verify(limiter).tryConsume(eq("o:0:brand-asset-upload-per-org"), eq(1L), any());
        mvc.perform(get(PUBLIC_PATH + "/" + id)).andExpect(status().isOk()).andExpect(content().bytes(png));
        postPlatform("FAVICON", image("jpg")).andExpect(status().isUnsupportedMediaType());

        mvc.perform(delete(SYSTEM_PATH + "/" + id)).andExpect(status().isNoContent());
        assertThat(stored()).isEmpty();
    }

    @Test
    void thePlatformAndAnOrganisationCannotDeleteEachOthersImages() throws Exception {
        String orgImage = upload(5, "LOGO", image("png")).get("mediaId").asText();
        String platformImage = new ObjectMapper().readTree(postPlatform("LOGO", image("png"))
                .andReturn().getResponse().getContentAsString()).get("data").get("mediaId").asText();

        // An organisation header does not change whose images the system path acts on.
        mvc.perform(delete(SYSTEM_PATH + "/" + orgImage).header("X-Org-Id", "5")).andExpect(status().isNotFound());
        mvc.perform(delete(ORG_PATH + "/" + platformImage).header("X-Org-Id", "5")).andExpect(status().isNotFound());
        mvc.perform(delete(ORG_PATH + "/" + platformImage).header("X-Org-Id", "0")).andExpect(status().isBadRequest());
        assertThat(stored()).hasSize(2);
    }

    @Test
    void anIdThatIsNotOursReachesNoFile() throws Exception {
        Files.createDirectories(root.resolve("org-5/proj-12"));
        Files.write(root.resolve("org-5/proj-12/a.png"), image("png"));

        for (String id : List.of("a.png", "..", "0".repeat(32) + "-" + "0".repeat(32) + ".svg",
                "0".repeat(32) + "-" + "0".repeat(32) + ".png")) {
            mvc.perform(get(PUBLIC_PATH + "/" + id)).andExpect(status().isNotFound());
        }
    }

    @Test
    void writesNeedAnOrganisation() throws Exception {
        mvc.perform(multipart(ORG_PATH).file(new MockMultipartFile("file", image("png"))).param("type", "LOGO"))
                .andExpect(status().isBadRequest());
        mvc.perform(delete(ORG_PATH + "/x").header("X-Org-Id", "0")).andExpect(status().isBadRequest());
    }

    @Test
    void withTheKeyCheckOnWritesNeedAKeyWithTheScopeAndReadsStayPublic() throws Exception {
        String id = upload(5, "LOGO", image("png")).get("mediaId").asText();
        mvc = mvc(Map.of("INTERNAL_API_AUTH_ENABLED", "true",
                "INTERNAL_API_KEY_TEMPLATE", "template-test-key-0123456789abcdefghijk",
                "INTERNAL_API_KEY_CHAT", "chat-test-key-0123456789abcdefghijklmno",
                "INTERNAL_API_KEY_ORG", "org-test-key-0123456789abcdefghijklmnop",
                "INTERNAL_API_KEY_CONTACT", CONTACT_KEY,
                "INTERNAL_API_KEY_MESSAGING", "messaging-test-key-0123456789abcdefghij",
                "INTERNAL_API_KEY_GATEWAY", GATEWAY_KEY));

        mvc.perform(get(PUBLIC_PATH + "/" + id)).andExpect(status().isOk());
        post(5, "LOGO", image("png")).andExpect(status().isUnauthorized());
        postPlatform("LOGO", image("png")).andExpect(status().isUnauthorized());
        mvc.perform(delete(ORG_PATH + "/" + id).header("X-Org-Id", "5").header("X-Internal-Api-Key", CONTACT_KEY))
                .andExpect(status().isForbidden());
        mvc.perform(delete(ORG_PATH + "/" + id).header("X-Org-Id", "5").header("X-Internal-Api-Key", GATEWAY_KEY))
                .andExpect(status().isNoContent());
    }

    @Test
    void uploadsAreLimitedPerOrganisationAndReadsAreLeftToTheGateway() throws Exception {
        mvc.perform(get(PUBLIC_PATH + "/x")).andExpect(status().isNotFound());
        verifyNoInteractions(limiter);

        String id = upload(5, "LOGO", image("png")).get("mediaId").asText();
        verify(limiter).tryConsume(eq("o:5:brand-asset-upload-per-org"), eq(1L),
                eq(new RateLimiterPort.Limit(20, 20, Duration.ofHours(1))));
        mvc.perform(delete(ORG_PATH + "/" + id).header("X-Org-Id", "5")).andExpect(status().isNoContent());
        verify(limiter).tryConsume(eq("o:5:brand-asset-delete-per-org"), eq(1L),
                eq(new RateLimiterPort.Limit(60, 60, Duration.ofHours(1))));
    }

    @Test
    void withoutItsSettingsWritesAnswer503() throws Exception {
        String id = upload(5, "LOGO", image("png")).get("mediaId").asText();
        mvc = mvc(Map.of("PROFILE_IMAGE_SECRET", ""));

        post(5, "LOGO", image("png")).andExpect(status().isServiceUnavailable());
        mvc.perform(delete(ORG_PATH + "/" + id).header("X-Org-Id", "5")).andExpect(status().isServiceUnavailable());
        mvc.perform(get(PUBLIC_PATH + "/" + id)).andExpect(status().isOk());
    }

    @Test
    void aShortSecretStopsTheStart() {
        assertThatIllegalArgumentException().isThrownBy(() -> new BrandAssetProperties("short", "http://h"));
    }
}
