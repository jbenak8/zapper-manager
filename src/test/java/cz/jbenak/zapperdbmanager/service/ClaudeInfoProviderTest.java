package cz.jbenak.zapperdbmanager.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.jbenak.zapperdbmanager.service.InfoProvider.InfoResult;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaudeInfoProviderTest {

    private static final List<String> CATEGORIES = List.of("Vir", "Bakterie", "Choroba");
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Answer of the Messages API: a reasoning block followed by the text block with the structured answer. */
    private static String answer(String structured) throws IOException {
        return """
                {"id": "msg_1", "type": "message", "role": "assistant", "model": "claude-haiku-5-5",
                 "content": [{"type": "thinking", "thinking": "", "signature": "abc"},
                             {"type": "text", "text": %s}],
                 "stop_reason": "end_turn", "usage": {"input_tokens": 300, "output_tokens": 90}}
                """.formatted(JSON.writeValueAsString(structured));
    }

    private static final String ADENOVIRUS = "{\"known\": true, \"summary\": \" Adenoviry (čeleď Adenoviridae) jsou "
            + "běžné neobalené viry s dvouřetězcovou DNA. \", \"category\": \"Vir\"}";

    // ------------------------------------------------------------------------------------------------ request

    @Test
    void requestAsksTheCheapModelForStructuredAnswer() throws Exception {
        JsonNode body = JSON.readTree(new ClaudeInfoProvider("key").requestBody("  BERCOVYVRED ", CATEGORIES));

        assertEquals("claude-haiku-5-5", body.path("model").asText());
        assertTrue(body.path("max_tokens").asInt() >= 1024);
        assertTrue(body.path("system").asText().contains("Adenoviry"));
        assertEquals("user", body.path("messages").get(0).path("role").asText());
        assertEquals("Název: BERCOVYVRED\nKategorie: Vir, Bakterie, Choroba",
                body.path("messages").get(0).path("content").asText());
        // parameters this model rejects are not sent
        assertFalse(body.has("temperature"));
        assertFalse(body.has("thinking"));

        JsonNode format = body.path("output_config").path("format");
        assertEquals("low", body.path("output_config").path("effort").asText());
        assertEquals("json_schema", format.path("type").asText());
        JsonNode schema = format.path("schema");
        assertEquals("object", schema.path("type").asText());
        assertFalse(schema.path("additionalProperties").asBoolean(true));
        assertEquals(List.of("known", "summary", "category"), texts(schema.path("required")));
        assertEquals(List.of("Vir", "Bakterie", "Choroba", "nezařazeno"),
                texts(schema.path("properties").path("category").path("enum")));
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.asText()));
        return values;
    }

    // ----------------------------------------------------------------------------------------------- response

    @Test
    void answerIsReadFromTheTextBlock() throws Exception {
        InfoResult result = new ClaudeInfoProvider("key").parseResponse(200, answer(ADENOVIRUS), CATEGORIES)
                .orElseThrow();

        assertEquals("Adenoviry (čeleď Adenoviridae) jsou běžné neobalené viry s dvouřetězcovou DNA.", result.summary());
        assertEquals("Vir", result.suggestedCategory());
        assertEquals("Vygenerováno modelem Claude Haiku 5.5", result.sourceTitle());
        assertNull(result.sourceUrl());
    }

    @Test
    void unknownNameAndUnfitCategoryAreHandled() throws Exception {
        ClaudeInfoProvider provider = new ClaudeInfoProvider("key");

        assertTrue(provider.parseResponse(200, answer(
                "{\"known\": false, \"summary\": \"\", \"category\": \"nezařazeno\"}"), CATEGORIES).isEmpty());
        InfoResult organ = provider.parseResponse(200, answer(
                "{\"known\": true, \"summary\": \"Ledvina je párový orgán.\", \"category\": \"nezařazeno\"}"),
                CATEGORIES).orElseThrow();
        assertNull(organ.suggestedCategory());
    }

    @Test
    void errorsAndRefusalsBecomeMessagesForTheUser() {
        ClaudeInfoProvider provider = new ClaudeInfoProvider("key");

        IOException invalidKey = assertThrows(IOException.class, () -> provider.parseResponse(401,
                INVALID_KEY,
                CATEGORIES));
        assertEquals("API klíč není platný. (invalid x-api-key)", invalidKey.getMessage());
        assertTrue(assertThrows(IOException.class, () -> provider.parseResponse(402, "{}", CATEGORIES))
                .getMessage().startsWith("Na účtu není kredit"));
        assertTrue(assertThrows(IOException.class, () -> provider.parseResponse(529, "<html>busy</html>", CATEGORIES))
                .getMessage().startsWith("Služba Claude je dočasně nedostupná"));
        assertTrue(assertThrows(IOException.class, () -> provider.parseResponse(200,
                "{\"content\": [], \"stop_reason\": \"refusal\"}", CATEGORIES)).getMessage().contains("odmítl"));
        assertTrue(assertThrows(IOException.class, () -> provider.parseResponse(200,
                "{\"content\": [{\"type\": \"text\", \"text\": \"{\\\"known\\\": tr\"}], \"stop_reason\": \"max_tokens\"}",
                CATEGORIES)).getMessage().contains("zkrácena"));
    }

    // ---------------------------------------------------------------------------------------- over the network

    private static final String MESSAGES = "/v1/messages";
    private static final String INVALID_KEY =
            "{\"type\": \"error\", \"error\": {\"type\": \"authentication_error\", \"message\": \"invalid x-api-key\"}}";

    @Test
    void requestIsSentWithTheRequiredHeaders() throws Exception {
        try (FakeApi api = new FakeApi()) {
            api.respond(200, answer(ADENOVIRUS));

            Optional<InfoResult> result = new ClaudeInfoProvider("sk-ant-test", api.endpoint(MESSAGES))
                    .lookup("Adenovirus", CATEGORIES);

            assertEquals("Vir", result.orElseThrow().suggestedCategory());
            assertEquals(1, api.requests().size());
            String head = api.head(0);
            assertTrue(head.startsWith("post /v1/messages http/1.1"), head);
            assertTrue(head.contains("x-api-key: sk-ant-test"), head);
            assertTrue(head.contains("anthropic-version: 2026-10-21"), head);
            assertTrue(head.contains("content-type: application/json"), head);
            assertEquals("Název: Adenovirus\nKategorie: Vir, Bakterie, Choroba",
                    JSON.readTree(api.body(0)).path("messages").get(0).path("content").asText());
        }
    }

    @Test
    void temporaryFailureIsRetriedOnce() throws Exception {
        try (FakeApi api = new FakeApi()) {
            api.respond(529, "{\"type\": \"error\", \"error\": {\"type\": \"overloaded_error\", \"message\": \"Overloaded\"}}");
            api.respond(200, answer(ADENOVIRUS));

            assertTrue(new ClaudeInfoProvider("key", api.endpoint(MESSAGES)).lookup("Adenovirus", CATEGORIES)
                    .isPresent());
            assertEquals(2, api.requests().size());
        }
    }

    // ------------------------------------------------------------------------------------- choice of the source

    /** Encyclopedia which always finds the same article and counts the questions. */
    private static final class FakeEncyclopedia implements InfoProvider {

        private int lookups;
        private boolean knowsNothing;

        @Override
        public Optional<InfoResult> lookup(String term, List<String> categories) {
            lookups++;
            return knowsNothing ? Optional.empty()
                    : Optional.of(new InfoResult("Z encyklopedie.", "Wikipedie: " + term, "https://x", null, null));
        }

        @Override
        public String describe() {
            return "encyklopedie";
        }
    }

    @Test
    void withoutModelOnlyTheEncyclopediaIsAsked() throws Exception {
        FakeEncyclopedia encyclopedia = new FakeEncyclopedia();
        PreferredInfoProvider provider = new PreferredInfoProvider(encyclopedia);

        assertFalse(provider.usesModel());
        assertEquals("Z encyklopedie.", provider.lookup("Adenovirus", CATEGORIES).orElseThrow().summary());
        assertEquals("encyklopedie", provider.describe());
        assertEquals(1, encyclopedia.lookups);
    }

    @Test
    void modelAnswersFirstAndEncyclopediaStepsInWhenItCannot() throws Exception {
        try (FakeApi api = new FakeApi()) {
            FakeEncyclopedia encyclopedia = new FakeEncyclopedia();
            PreferredInfoProvider provider = new PreferredInfoProvider(encyclopedia);
            provider.setModel(new ClaudeInfoProvider("sk-ant-test", api.endpoint(MESSAGES)));
            assertTrue(provider.usesModel());
            assertTrue(provider.describe().contains("Claude Haiku 5.5"));

            // the model knows the name: the encyclopedia is not needed
            api.respond(200, answer(ADENOVIRUS));
            assertEquals("Vir", provider.lookup("Adenovirus", CATEGORIES).orElseThrow().suggestedCategory());
            assertEquals(0, encyclopedia.lookups);

            // the model does not know the name
            api.respond(200, answer("{\"known\": false, \"summary\": \"\", \"category\": \"nezařazeno\"}"));
            InfoResult unknown = provider.lookup("0HC044", CATEGORIES).orElseThrow();
            assertEquals("Z encyklopedie.", unknown.summary());
            assertEquals("Model název nepoznal, výsledek je z Wikipedie.", unknown.note());

            // the paid service fails (not retried: the key is wrong)
            api.respond(401, INVALID_KEY);
            InfoResult failed = provider.lookup("Adenovirus", CATEGORIES).orElseThrow();
            assertEquals("Z encyklopedie.", failed.summary());
            assertTrue(failed.note().contains("API klíč není platný"), failed.note());

            // nothing to fall back to: the user sees the reason
            encyclopedia.knowsNothing = true;
            api.respond(401, INVALID_KEY);
            assertTrue(assertThrows(IOException.class, () -> provider.lookup("Adenovirus", CATEGORIES))
                    .getMessage().startsWith("API klíč není platný"));

            // back to the encyclopedia alone
            provider.setModel(null);
            assertFalse(provider.usesModel());
        }
    }
}
