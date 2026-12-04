package cz.jbenak.zapperdbmanager.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.jbenak.zapperdbmanager.service.InfoProvider.InfoResult;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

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
                "{\"type\": \"error\", \"error\": {\"type\": \"authentication_error\", \"message\": \"invalid x-api-key\"}}",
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

    @Test
    void requestIsSentWithTheRequiredHeaders() throws Exception {
        try (FakeApi api = new FakeApi()) {
            api.respond(200, answer(ADENOVIRUS));

            Optional<InfoResult> result = new ClaudeInfoProvider("sk-ant-test", api.endpoint())
                    .lookup("Adenovirus", CATEGORIES);

            assertEquals("Vir", result.orElseThrow().suggestedCategory());
            assertEquals(1, api.requests.size());
            String request = api.requests.get(0);
            String head = request.substring(0, request.indexOf("\r\n\r\n")).toLowerCase(Locale.ROOT);
            assertTrue(head.startsWith("post /v1/messages http/1.1"), head);
            assertTrue(head.contains("x-api-key: sk-ant-test"), head);
            assertTrue(head.contains("anthropic-version: 2026-10-21"), head);
            assertTrue(head.contains("content-type: application/json"), head);
            JsonNode body = JSON.readTree(request.substring(request.indexOf("\r\n\r\n") + 4));
            assertEquals("Název: Adenovirus\nKategorie: Vir, Bakterie, Choroba",
                    body.path("messages").get(0).path("content").asText());
        }
    }

    @Test
    void temporaryFailureIsRetriedOnce() throws Exception {
        try (FakeApi api = new FakeApi()) {
            api.respond(529, "{\"type\": \"error\", \"error\": {\"type\": \"overloaded_error\", \"message\": \"Overloaded\"}}");
            api.respond(200, answer(ADENOVIRUS));

            assertTrue(new ClaudeInfoProvider("key", api.endpoint()).lookup("Adenovirus", CATEGORIES).isPresent());
            assertEquals(2, api.requests.size());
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
    void withoutKeyOnlyTheEncyclopediaIsAsked() throws Exception {
        try (FakeApi api = new FakeApi()) {
            FakeEncyclopedia encyclopedia = new FakeEncyclopedia();
            PreferredInfoProvider provider = new PreferredInfoProvider(encyclopedia, api.endpoint());
            provider.setApiKey("  ");

            assertFalse(provider.usesClaude());
            assertEquals("Z encyklopedie.", provider.lookup("Adenovirus", CATEGORIES).orElseThrow().summary());
            assertEquals("encyklopedie", provider.describe());
            assertTrue(api.requests.isEmpty());
        }
    }

    @Test
    void modelAnswersFirstAndEncyclopediaStepsInWhenItCannot() throws Exception {
        try (FakeApi api = new FakeApi()) {
            FakeEncyclopedia encyclopedia = new FakeEncyclopedia();
            PreferredInfoProvider provider = new PreferredInfoProvider(encyclopedia, api.endpoint());
            provider.setApiKey("sk-ant-test");
            assertTrue(provider.usesClaude());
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
            api.respond(401, "{\"type\": \"error\", \"error\": {\"type\": \"authentication_error\", \"message\": \"invalid x-api-key\"}}");
            InfoResult failed = provider.lookup("Adenovirus", CATEGORIES).orElseThrow();
            assertEquals("Z encyklopedie.", failed.summary());
            assertTrue(failed.note().contains("API klíč není platný"), failed.note());

            // nothing to fall back to: the user sees the reason
            encyclopedia.knowsNothing = true;
            api.respond(401, "{\"type\": \"error\", \"error\": {\"type\": \"authentication_error\", \"message\": \"invalid x-api-key\"}}");
            assertTrue(assertThrows(IOException.class, () -> provider.lookup("Adenovirus", CATEGORIES))
                    .getMessage().startsWith("API klíč není platný"));
        }
    }

    /**
     * Minimal HTTP server standing in for the Messages API: records the requests and plays back the
     * prepared responses.
     */
    private static final class FakeApi implements AutoCloseable {

        private final ServerSocket server = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
        private final List<String> requests = new CopyOnWriteArrayList<>();
        private final Deque<String> responses = new ArrayDeque<>();

        private FakeApi() throws IOException {
            Thread thread = new Thread(this::serve, "fake-api");
            thread.setDaemon(true);
            thread.start();
        }

        private URI endpoint() {
            return URI.create("http://127.0.0.1:" + server.getLocalPort() + "/v1/messages");
        }

        private synchronized void respond(int status, String body) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            responses.add("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nContent-Length: "
                    + bytes.length + "\r\nConnection: close\r\n\r\n" + body);
        }

        private synchronized String nextResponse() {
            return responses.isEmpty() ? "HTTP/1.1 500 X\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    : responses.poll();
        }

        private void serve() {
            while (!server.isClosed()) {
                try (Socket socket = server.accept()) {
                    requests.add(read(socket.getInputStream()));
                    OutputStream out = socket.getOutputStream();
                    out.write(nextResponse().getBytes(StandardCharsets.UTF_8));
                    out.flush();
                } catch (IOException e) {
                    // the server was closed or the client went away
                }
            }
        }

        /** Reads the head of the request and as many bytes of the body as Content-Length says. */
        private static String read(InputStream in) throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            int headEnd = -1;
            int contentLength = 0;
            while (headEnd < 0 || bytes.size() < headEnd + 4 + contentLength) {
                int next = in.read();
                if (next < 0) {
                    break;
                }
                bytes.write(next);
                if (headEnd < 0 && next == '\n') {
                    String text = bytes.toString(StandardCharsets.UTF_8);
                    headEnd = text.indexOf("\r\n\r\n");
                    if (headEnd >= 0) {
                        contentLength = contentLength(text.substring(0, headEnd));
                    }
                }
            }
            return bytes.toString(StandardCharsets.UTF_8);
        }

        private static int contentLength(String head) {
            for (String line : head.split("\r\n")) {
                if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                    return Integer.parseInt(line.substring(line.indexOf(':') + 1).strip());
                }
            }
            return 0;
        }

        @Override
        public void close() throws IOException {
            server.close();
        }
    }
}
