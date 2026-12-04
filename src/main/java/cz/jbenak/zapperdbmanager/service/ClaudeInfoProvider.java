package cz.jbenak.zapperdbmanager.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Asks a Claude model (Anthropic Messages API) what a name stands for. Unlike an encyclopedia search the model
 * copes with names written without diacritics, shortened or joined together, writes the answer in Czech in the
 * wanted style and puts the name into one of the categories of the program.
 * <p>
 * The API is called directly over HTTPS with the HTTP client of the JDK. Every request is paid from the
 * account the API key belongs to.
 */
public final class ClaudeInfoProvider implements InfoProvider {

    /** Fast and cheap model, sufficient for a two-sentence description and a classification. */
    public static final String MODEL = "claude-haiku-5-5";
    public static final String MODEL_NAME = "Claude Haiku 5.5";

    private static final URI DEFAULT_ENDPOINT = URI.create("https://api.anthropic.com/v1/messages");
    private static final String API_VERSION = "2026-10-21";
    /** Room for the reasoning of the model and the short answer; only produced tokens are paid. */
    private static final int MAX_TOKENS = 4096;

    private final String apiKey;
    private final URI endpoint;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public ClaudeInfoProvider(String apiKey) {
        this(apiKey, DEFAULT_ENDPOINT);
    }

    /**
     * @param endpoint address of the Messages API, replaced in tests
     */
    ClaudeInfoProvider(String apiKey, URI endpoint) {
        this.apiKey = apiKey;
        this.endpoint = endpoint;
    }

    @Override
    public Optional<InfoResult> lookup(String term, List<String> categories)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(60))
                .header("content-type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", API_VERSION)
                .POST(HttpRequest.BodyPublishers.ofString(requestBody(term, categories), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = send(request);
        if (isTemporaryFailure(response.statusCode())) {
            // overload and rate limits pass quickly, one more attempt is worth it
            Thread.sleep(2000);
            response = send(request);
        }
        return parseResponse(response.statusCode(), response.body(), categories);
    }

    private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static boolean isTemporaryFailure(int status) {
        return status == 429 || status >= 500;
    }

    @Override
    public String describe() {
        return "Hledá se pomocí modelu " + MODEL_NAME + ", výraz se odesílá na api.anthropic.com "
                + "(placená služba). Když model nic neví, zkusí se Wikipedie.";
    }

    /**
     * Builds the JSON body of the request. The answer is constrained by a JSON schema, so it can be read
     * reliably: whether the name is known, the description and one of the offered categories.
     */
    String requestBody(String term, List<String> categories) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", MODEL);
        root.put("max_tokens", MAX_TOKENS);
        root.put("system", ModelAnswers.SYSTEM_PROMPT);
        ObjectNode message = root.putArray("messages").addObject();
        message.put("role", "user");
        message.put("content", ModelAnswers.question(term, categories));

        ObjectNode outputConfig = root.putObject("output_config");
        // a short factual answer needs little deliberation
        outputConfig.put("effort", "low");
        ObjectNode format = outputConfig.putObject("format");
        format.put("type", "json_schema");
        ModelAnswers.describeAnswer(format.putObject("schema"), categories);
        return root.toString();
    }

    /**
     * Reads the answer of the API.
     *
     * @return the description; empty when the model does not know the name
     * @throws IOException with a message for the user when the API reports an error or declines to answer
     */
    Optional<InfoResult> parseResponse(int status, String body, List<String> categories) throws IOException {
        JsonNode root;
        try {
            root = mapper.readTree(body == null ? "" : body);
        } catch (JsonProcessingException e) {
            throw new IOException(errorMessage(status, null), e);
        }
        if (status != 200) {
            throw new IOException(errorMessage(status, root.path("error").path("message").asText(null)));
        }
        String stopReason = root.path("stop_reason").asText("");
        if ("refusal".equals(stopReason)) {
            throw new IOException(ModelAnswers.REFUSED);
        }
        if ("max_tokens".equals(stopReason)) {
            throw new IOException(ModelAnswers.TRUNCATED);
        }
        // the answer may be preceded by blocks with the reasoning of the model: read the text blocks only
        StringBuilder text = new StringBuilder();
        for (JsonNode block : root.path("content")) {
            if ("text".equals(block.path("type").asText())) {
                text.append(block.path("text").asText(""));
            }
        }
        return ModelAnswers.read(mapper, text.toString(), categories, ModelAnswers.GENERATED_BY + MODEL_NAME);
    }

    private static String errorMessage(int status, String detail) {
        String message = switch (status) {
            case 401 -> "API klíč není platný.";
            case 402 -> "Na účtu není kredit nebo je problém s platbou.";
            case 403 -> "Tento API klíč nemá k modelu přístup.";
            case 404 -> "Model " + MODEL + " není pro tento účet dostupný.";
            case 429 -> "Byl překročen limit požadavků nebo útraty.";
            case 500, 529 -> "Služba Claude je dočasně nedostupná.";
            default -> "Služba Claude odpověděla chybou " + status + ".";
        };
        return detail == null || detail.isBlank() ? message : message + " (" + detail + ")";
    }
}
