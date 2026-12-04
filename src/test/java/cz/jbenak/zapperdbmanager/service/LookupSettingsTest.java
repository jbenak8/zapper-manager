package cz.jbenak.zapperdbmanager.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Choice of the service looking information up, stored in the program database.
 */
class LookupSettingsTest {

    private static final String CLAUDE_KEY = "claude.api.key";

    @TempDir
    Path folder;

    private AnnotationService store;
    private LookupSettings settings;

    @BeforeEach
    void open() {
        store = AnnotationService.open(folder.resolve("test.db"));
        settings = new LookupSettings(store);
    }

    @AfterEach
    void close() {
        store.close();
    }

    @Test
    void nothingStoredMeansWikipedia() {
        assertEquals(LookupService.WIKIPEDIA, settings.service());
        assertNull(settings.createProvider());
        assertNull(settings.apiKey(LookupService.GEMINI));
        assertEquals("gemini-3.8-flash", settings.model(LookupService.GEMINI));
        assertNull(settings.model(LookupService.WIKIPEDIA));
    }

    @Test
    void keyStoredByTheOlderVersionStillMeansClaude() {
        store.setSetting(CLAUDE_KEY, "sk-ant-test");

        assertEquals(LookupService.CLAUDE, settings.service());
        assertInstanceOf(ClaudeInfoProvider.class, settings.createProvider());
        assertEquals(ClaudeInfoProvider.MODEL, settings.model(LookupService.CLAUDE));
    }

    @Test
    void freeServiceIsStoredWithItsKeyAndModel() {
        settings.store(LookupService.GROQ, " gsk-test ", "  ");

        assertEquals(LookupService.GROQ, settings.service());
        assertEquals("gsk-test", settings.apiKey(LookupService.GROQ));
        assertEquals("openai/gpt-oss-120b", settings.model(LookupService.GROQ));
        // the default model is not stored, a later default reaches the user
        assertNull(store.getSetting("groq.model"));
        InfoProvider provider = settings.createProvider();
        assertInstanceOf(ChatInfoProvider.class, provider);
        assertTrue(provider.describe().contains("openai/gpt-oss-120b"), provider.describe());
        assertTrue(provider.describe().contains("Groq"), provider.describe());

        settings.store(LookupService.GROQ, "gsk-test", " qwen/qwen3.8-27b ");
        assertEquals("qwen/qwen3.8-27b", settings.model(LookupService.GROQ));
        assertTrue(settings.createProvider().describe().contains("qwen/qwen3.8-27b"));
        settings.store(LookupService.GROQ, "gsk-test", "openai/gpt-oss-120b");
        assertNull(store.getSetting("groq.model"));
    }

    @Test
    void switchingServicesKeepsTheirKeys() {
        store.setSetting(CLAUDE_KEY, "sk-ant-test");
        settings.store(LookupService.GEMINI, "gemini-key", null);
        assertEquals(LookupService.GEMINI, settings.service());

        settings.store(LookupService.WIKIPEDIA, null, null);
        assertEquals(LookupService.WIKIPEDIA, settings.service());
        assertNull(settings.createProvider());
        assertEquals("gemini-key", settings.apiKey(LookupService.GEMINI));
        assertEquals("sk-ant-test", settings.apiKey(LookupService.CLAUDE));

        settings.store(LookupService.CLAUDE, "sk-ant-test", null);
        assertEquals(LookupService.CLAUDE, settings.service());
        assertEquals("gemini-key", settings.apiKey(LookupService.GEMINI));
    }

    @Test
    void serviceWithoutKeyLeavesTheLookupsToWikipedia() {
        settings.store(LookupService.OPENROUTER, "  ", "google/gemma-4-31b-it:free");

        assertEquals(LookupService.WIKIPEDIA, settings.service());
        assertNull(settings.createProvider());
    }

    @Test
    void everyModelServiceHasWhatTheDialogShows() {
        for (LookupService service : LookupService.values()) {
            assertEquals(service, LookupService.byId(service.getId()));
            assertNotNull(service.getDescription());
            assertEquals(service != LookupService.WIKIPEDIA, service.needsKey());
            if (service.needsKey()) {
                assertTrue(service.getKeyPage().startsWith("https://"), service.getKeyPage());
                assertNotNull(service.getDefaultModel());
                assertNotNull(service.createProvider("key", null));
            }
            if (service.hasModelChoice()) {
                assertTrue(service.getEndpoint().startsWith("https://"), service.getEndpoint());
            }
        }
        assertEquals(LookupService.WIKIPEDIA, LookupService.byId("unknown"));
        assertEquals("Google Gemini – bezplatná úroveň", LookupService.GEMINI.toString());
    }
}
