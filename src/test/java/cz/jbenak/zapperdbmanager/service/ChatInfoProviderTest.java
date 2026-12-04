package cz.jbenak.zapperdbmanager.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.jbenak.zapperdbmanager.service.InfoProvider.InfoResult;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Model services with the chat completions interface (Google Gemini, Groq, OpenRouter).
 */
class ChatInfoProviderTest {

    private static final List<String> CATEGORIES = List.of("Vir", "Bakterie", "Choroba");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PATH = "/v1/chat/completions";
    private static final String MODEL = "test-model";
    private static final String ADENOVIRUS = "{\"known\": true, \"summary\": \"Adenoviry jsou běžné neobalené viry.\", "
            + "\"category\": \"Vir\"}";
    private static final String SCHEMA_REJECTED =
            "{\"error\": {\"message\": \"response_format json_schema is not supported by this model\"}}";

    private static ChatInfoProvider provider(URI endpoint) {
        return new ChatInfoProvider("Zkušební služba", endpoint, MODEL, "test-key", "low");
    }

    private static ChatInfoProvider provider() {
        return provider(URI.create("http://127.0.0.1:9" + PATH));
    }

    /** Answer of the chat completions interface with the given text of the model. */
    private static String answer(String text, String finishReason) throws IOException {
        return """
                {"id": "c1", "object": "chat.completion", "model": "test-model",
                 "choices": [{"index": 0, "finish_reason": "%s",
                              "message": {"role": "assistant", "content": %s}}],
                 "usage": {"prompt_tokens": 300, "completion_tokens": 60}}
                """.formatted(finishReason, JSON.writeValueAsString(text));
    }

    private static String answer(String text) throws IOException {
        return answer(text, "stop");
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.asText()));
        return values;
    }

    // ------------------------------------------------------------------------------------------------ request

    @Test
    void structuredRequestDescribesTheWantedAnswer() throws Exception {
        JsonNode body = JSON.readTree(provider().requestBody("  BERCOVYVRED ", CATEGORIES, true));

        assertEquals(MODEL, body.path("model").asText());
        assertEquals("system", body.path("messages").get(0).path("role").asText());
        String system = body.path("messages").get(0).path("content").asText();
        assertTrue(system.contains("Adenoviry"), system);
        assertTrue(system.contains("objektem JSON"), system);
        assertEquals("user", body.path("messages").get(1).path("role").asText());
        assertEquals("Název: BERCOVYVRED\nKategorie: Vir, Bakterie, Choroba",
                body.path("messages").get(1).path("content").asText());
        assertEquals("low", body.path("reasoning_effort").asText());

        JsonNode format = body.path("response_format");
        assertEquals("json_schema", format.path("type").asText());
        assertTrue(format.path("json_schema").path("strict").asBoolean());
        assertFalse(format.path("json_schema").path("name").asText().isEmpty());
        JsonNode schema = format.path("json_schema").path("schema");
        assertFalse(schema.path("additionalProperties").asBoolean(true));
        assertEquals(List.of("known", "summary", "category"), texts(schema.path("required")));
        assertEquals(List.of("Vir", "Bakterie", "Choroba", "nezařazeno"),
                texts(schema.path("properties").path("category").path("enum")));
    }

    @Test
    void plainRequestCarriesNothingAModelCouldReject() throws Exception {
        JsonNode body = JSON.readTree(provider().requestBody("Adenovirus", CATEGORIES, false));

        List<String> fields = new ArrayList<>();
        body.fieldNames().forEachRemaining(fields::add);
        assertEquals(List.of("model", "messages"), fields);
        assertTrue(body.path("messages").get(0).path("content").asText().contains("objektem JSON"));
    }

    // ----------------------------------------------------------------------------------------------- response

    @Test
    void answerIsReadFromTheMessage() throws Exception {
        InfoResult result = provider().parseResponse(200, answer(ADENOVIRUS), CATEGORIES).orElseThrow();

        assertEquals("Adenoviry jsou běžné neobalené viry.", result.summary());
        assertEquals("Vir", result.suggestedCategory());
        assertEquals("Vygenerováno modelem test-model (Zkušební služba)", result.sourceTitle());
        assertNull(result.sourceUrl());
    }

    @Test
    void answerWrappedInOtherTextIsStillRead() throws Exception {
        ChatInfoProvider provider = provider();

        InfoResult fenced = provider.parseResponse(200, answer("Zde je odpověď:\n```json\n"
                + "{\"known\": \"true\", \"summary\": \"Borelie jsou spirálovité bakterie.\", \"category\": \"bakterie\"}"
                + "\n```"), CATEGORIES).orElseThrow();
        assertEquals("Borelie jsou spirálovité bakterie.", fenced.summary());
        // the category is recognised whatever its case
        assertEquals("Bakterie", fenced.suggestedCategory());

        InfoResult afterThinking = provider.parseResponse(200, answer("<think>Formát {known, summary}.</think>"
                + "{\"known\": true, \"summary\": \"Ledvina je párový orgán.\", \"category\": \"nezařazeno\"}"),
                CATEGORIES).orElseThrow();
        assertEquals("Ledvina je párový orgán.", afterThinking.summary());
        assertNull(afterThinking.suggestedCategory());

        String parts = "{\"choices\": [{\"finish_reason\": \"stop\", \"message\": {\"content\": [{\"type\": \"text\", "
                + "\"text\": " + JSON.writeValueAsString(ADENOVIRUS) + "}]}}]}";
        assertEquals("Vir", provider.parseResponse(200, parts, CATEGORIES).orElseThrow().suggestedCategory());
    }

    @Test
    void unknownNameGivesNothing() throws Exception {
        assertTrue(provider().parseResponse(200, answer(
                "{\"known\": false, \"summary\": \"\", \"category\": \"nezařazeno\"}"), CATEGORIES).isEmpty());
    }

    @Test
    void errorsBecomeMessagesForTheUser() {
        ChatInfoProvider provider = provider();

        // Google wraps the error in a list and reports a wrong key as a bad request
        assertEquals("API klíč není platný nebo nemá k modelu přístup. (Please pass a valid API key)",
                message(provider, 400, "[{\"error\": {\"code\": 400, \"message\": \"Please pass a valid API key\"}}]"));
        assertEquals("API klíč není platný nebo nemá k modelu přístup. (Invalid API Key)",
                message(provider, 401, "{\"error\": {\"message\": \"Invalid API Key\", \"code\": \"invalid_api_key\"}}"));
        assertEquals("Služba Zkušební služba požadavek odmítla. (Unknown field)",
                message(provider, 400, "{\"error\": {\"message\": \"Unknown field\"}}"));
        assertEquals("Služba Zkušební služba model test-model nenabízí.", message(provider, 404, "{}"));
        assertTrue(message(provider, 429, "{\"error\": {\"message\": \"Rate limit\\n  reached " + "x".repeat(400)
                + "\"}}").startsWith("Limit bezplatných dotazů je vyčerpán, zkuste to později. (Rate limit reached xx"));
        assertTrue(message(provider, 429, "{\"error\": {\"message\": \"" + "x".repeat(400) + "\"}}").length() < 300);
        assertEquals("Služba Zkušební služba je dočasně nedostupná.", message(provider, 503, "<html>busy</html>"));
        assertEquals("Služba Zkušební služba nevrátila žádnou odpověď. (Provider returned error)",
                message(provider, 200, "{\"error\": {\"message\": \"Provider returned error\"}}"));
        assertEquals("Služba Zkušební služba odpověděla chybou 418. (teapot)",
                message(provider, 418, "{\"error\": \"teapot\"}"));
    }

    @Test
    void unusableAnswersAreReported() {
        ChatInfoProvider provider = provider();

        assertTrue(assertThrows(IOException.class, () -> provider.parseResponse(200,
                answer("", "content_filter"), CATEGORIES)).getMessage().contains("odmítl"));
        assertTrue(assertThrows(IOException.class, () -> provider.parseResponse(200,
                answer("{\"known\": tr", "length"), CATEGORIES)).getMessage().contains("zkrácena"));
        assertEquals("Odpovědi modelu nelze porozumět.", assertThrows(IOException.class,
                () -> provider.parseResponse(200, answer("Adenovirus je virus."), CATEGORIES)).getMessage());
        assertEquals("Odpovědi modelu nelze porozumět.", assertThrows(IOException.class,
                () -> provider.parseResponse(200, answer(""), CATEGORIES)).getMessage());
    }

    private static String message(ChatInfoProvider provider, int status, String body) {
        return assertThrows(IOException.class, () -> provider.parseResponse(status, body, CATEGORIES)).getMessage();
    }

    // ---------------------------------------------------------------------------------------- over the network

    @Test
    void requestIsSentWithTheKeyAsBearerToken() throws Exception {
        try (FakeApi api = new FakeApi()) {
            api.respond(200, answer(ADENOVIRUS));

            assertEquals("Vir", provider(api.endpoint(PATH)).lookup("Adenovirus", CATEGORIES).orElseThrow()
                    .suggestedCategory());
            assertEquals(1, api.requests().size());
            String head = api.head(0);
            assertTrue(head.startsWith("post /v1/chat/completions http/1.1"), head);
            assertTrue(head.contains("authorization: bearer test-key"), head);
            assertTrue(head.contains("content-type: application/json"), head);
            assertTrue(JSON.readTree(api.body(0)).has("response_format"));
        }
    }

    @Test
    void modelRejectingTheSchemaIsAskedPlainlyFromThenOn() throws Exception {
        try (FakeApi api = new FakeApi()) {
            ChatInfoProvider provider = provider(api.endpoint(PATH));
            api.respond(400, SCHEMA_REJECTED);
            api.respond(200, answer("```json\n" + ADENOVIRUS + "\n```"));
            api.respond(200, answer(ADENOVIRUS));

            assertEquals("Vir", provider.lookup("Adenovirus", CATEGORIES).orElseThrow().suggestedCategory());
            assertEquals(2, api.requests().size());
            assertTrue(JSON.readTree(api.body(0)).has("response_format"));
            assertFalse(JSON.readTree(api.body(1)).has("response_format"));
            assertFalse(JSON.readTree(api.body(1)).has("reasoning_effort"));

            // the next question goes plainly straight away, the free requests are not wasted
            assertTrue(provider.lookup("Adenovirus", CATEGORIES).isPresent());
            assertEquals(3, api.requests().size());
            assertFalse(JSON.readTree(api.body(2)).has("response_format"));
        }
    }

    @Test
    void wrongKeyIsNotAskedTwice() throws Exception {
        try (FakeApi api = new FakeApi()) {
            api.respond(400, "[{\"error\": {\"code\": 400, \"message\": \"Please pass a valid API key\"}}]");

            ChatInfoProvider provider = provider(api.endpoint(PATH));
            assertTrue(assertThrows(IOException.class, () -> provider.lookup("Adenovirus", CATEGORIES))
                    .getMessage().contains("valid API key"));
            assertEquals(1, api.requests().size());
        }
    }

    @Test
    void exhaustedLimitIsNotRetriedButOverloadIs() throws Exception {
        try (FakeApi api = new FakeApi()) {
            ChatInfoProvider provider = provider(api.endpoint(PATH));
            api.respond(429, "{\"error\": {\"message\": \"Rate limit reached\"}}");
            assertTrue(assertThrows(IOException.class, () -> provider.lookup("Adenovirus", CATEGORIES))
                    .getMessage().startsWith("Limit bezplatných dotazů je vyčerpán"));
            assertEquals(1, api.requests().size());

            api.respond(503, "{\"error\": {\"message\": \"Overloaded\"}}");
            api.respond(200, answer(ADENOVIRUS));
            assertTrue(provider.lookup("Adenovirus", CATEGORIES).isPresent());
            assertEquals(3, api.requests().size());
        }
    }
}
