package cz.jbenak.zapperdbmanager.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Asks a language model of a service with the widespread "chat completions" interface (Google Gemini, Groq,
 * OpenRouter, ...) what a name stands for. These services offer a free level with limits on the number of
 * requests, so the lookups cost nothing.
 * <p>
 * The service is first asked for an answer held to a JSON schema. Not every model can do that: when the
 * request is rejected, the model is asked plainly and the answer is picked out of its text.
 */
public final class ChatInfoProvider implements InfoProvider {

    private static final String CONTENT = "content";
    private static final String MESSAGE = "message";
    private static final int MAX_DETAIL_LENGTH = 200;

    private final String serviceName;
    private final URI endpoint;
    private final String model;
    private final String apiKey;
    private final String reasoningEffort;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    /** Set once the service turned out not to accept the description of the wanted answer. */
    private volatile boolean plainRequests;

    /**
     * @param serviceName     name of the service shown to the user, e.g. "Google Gemini"
     * @param endpoint        address of the chat completions interface
     * @param reasoningEffort how much the model should deliberate, {@code null} when the service has no such
     *                        setting
     */
    public ChatInfoProvider(String serviceName, URI endpoint, String model, String apiKey, String reasoningEffort) {
        this.serviceName = serviceName;
        this.endpoint = endpoint;
        this.model = model;
        this.apiKey = apiKey;
        this.reasoningEffort = reasoningEffort;
    }

    @Override
    public Optional<InfoResult> lookup(String term, List<String> categories)
            throws IOException, InterruptedException {
        boolean structured = !plainRequests;
        HttpResponse<String> response = send(requestBody(term, categories, structured));
        if (structured && isRejectedRequest(response)) {
            // the model cannot be held to the layout of the answer: ask plainly and remember it
            response = send(requestBody(term, categories, false));
            plainRequests = response.statusCode() == 200;
        } else if (response.statusCode() >= 500) {
            // overload passes quickly, one more attempt is worth it
            Thread.sleep(2000);
            response = send(requestBody(term, categories, structured));
        }
        return parseResponse(response.statusCode(), response.body(), categories);
    }

    private HttpResponse<String> send(String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * @return true when the service refused the request itself, not the key it came with.
     */
    private static boolean isRejectedRequest(HttpResponse<String> response) {
        int status = response.statusCode();
        String body = response.body() == null ? "" : response.body().toLowerCase(Locale.ROOT);
        return (status == 400 || status == 422) && !body.contains("api key");
    }

    @Override
    public String describe() {
        return "Hledá se pomocí modelu " + model + ", výraz se odesílá službě " + serviceName
                + " (bezplatná úroveň má limit počtu dotazů). Když model nic neví, zkusí se Wikipedie.";
    }

    /**
     * Builds the JSON body of the request.
     *
     * @param structured true to ask for an answer held to the JSON schema, false to ask plainly
     */
    String requestBody(String term, List<String> categories, boolean structured) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        ArrayNode messages = root.putArray("messages");
        messages.addObject().put("role", "system")
                .put(CONTENT, ModelAnswers.SYSTEM_PROMPT + "\n\n" + ModelAnswers.JSON_INSTRUCTION);
        messages.addObject().put("role", "user").put(CONTENT, ModelAnswers.question(term, categories));
        if (structured) {
            if (reasoningEffort != null) {
                // a short factual answer needs little deliberation
                root.put("reasoning_effort", reasoningEffort);
            }
            ObjectNode format = root.putObject("response_format");
            format.put("type", "json_schema");
            ObjectNode jsonSchema = format.putObject("json_schema");
            jsonSchema.put("name", "name_info");
            jsonSchema.put("strict", true);
            ModelAnswers.describeAnswer(jsonSchema.putObject("schema"), categories);
        }
        return root.toString();
    }

    /**
     * Reads the answer of the service.
     *
     * @return the description; empty when the model does not know the name
     * @throws IOException with a message for the user when the service reports an error or gives no answer
     */
    Optional<InfoResult> parseResponse(int status, String body, List<String> categories) throws IOException {
        JsonNode root;
        try {
            root = mapper.readTree(body == null ? "" : body);
        } catch (JsonProcessingException e) {
            throw new IOException(errorMessage(status, null), e);
        }
        if (root.isArray()) {
            // some services wrap the error in a list
            root = root.path(0);
        }
        JsonNode choice = root.path("choices").path(0);
        if (status != 200 || choice.isMissingNode()) {
            String detail = errorDetail(root.path("error"));
            // some services report a wrong key as a bad request
            boolean wrongKey = status == 400 && detail.toLowerCase(Locale.ROOT).contains("api key");
            throw new IOException(errorMessage(wrongKey ? 401 : status, detail));
        }
        String finishReason = choice.path("finish_reason").asText("");
        if ("content_filter".equals(finishReason)) {
            throw new IOException(ModelAnswers.REFUSED);
        }
        if ("length".equals(finishReason)) {
            throw new IOException(ModelAnswers.TRUNCATED);
        }
        return ModelAnswers.read(mapper, text(choice.path(MESSAGE).path(CONTENT)), categories,
                ModelAnswers.GENERATED_BY + model + " (" + serviceName + ")");
    }

    /**
     * @return text of the message: usually one string, sometimes a list of parts.
     */
    private static String text(JsonNode content) {
        if (!content.isArray()) {
            return content.asText("");
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode part : content) {
            text.append(part.path("text").asText(""));
        }
        return text.toString();
    }

    private static String errorDetail(JsonNode error) {
        String detail = error.isTextual() ? error.asText() : error.path(MESSAGE).asText("");
        detail = detail.replaceAll("\\s+", " ").strip();
        return detail.length() <= MAX_DETAIL_LENGTH ? detail : detail.substring(0, MAX_DETAIL_LENGTH) + "…";
    }

    private String errorMessage(int status, String detail) {
        String service = "Služba " + serviceName;
        String message = switch (status) {
            case 200 -> service + " nevrátila žádnou odpověď.";
            case 400, 422 -> service + " požadavek odmítla.";
            case 401, 403 -> "API klíč není platný nebo nemá k modelu přístup.";
            case 402 -> service + " hlásí záporný zůstatek na účtu.";
            case 404 -> service + " model " + model + " nenabízí.";
            case 429 -> "Limit bezplatných dotazů je vyčerpán, zkuste to později.";
            default -> service + (status >= 500 ? " je dočasně nedostupná." : " odpověděla chybou " + status + ".");
        };
        return detail == null || detail.isBlank() ? message : message + " (" + detail + ")";
    }
}
