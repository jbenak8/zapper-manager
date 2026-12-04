package cz.jbenak.zapperdbmanager.service;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Optional;

/**
 * Chooses the source of information: the Claude model when an API key is set, otherwise Wikipedia. Wikipedia
 * also steps in when the model does not know the name or the paid service fails.
 */
public final class PreferredInfoProvider implements InfoProvider {

    private final InfoProvider encyclopedia;
    private final URI claudeEndpoint;
    private volatile String apiKey;

    public PreferredInfoProvider(InfoProvider encyclopedia) {
        this(encyclopedia, null);
    }

    /**
     * @param claudeEndpoint address of the Claude API replaced in tests, {@code null} for the real one
     */
    PreferredInfoProvider(InfoProvider encyclopedia, URI claudeEndpoint) {
        this.encyclopedia = encyclopedia;
        this.claudeEndpoint = claudeEndpoint;
    }

    /**
     * Sets the key of the Claude API; {@code null} or a blank text switches to Wikipedia only.
     */
    public void setApiKey(String apiKey) {
        this.apiKey = apiKey == null || apiKey.isBlank() ? null : apiKey.strip();
    }

    public boolean usesClaude() {
        return apiKey != null;
    }

    @Override
    public Optional<InfoResult> lookup(String term, List<String> categories)
            throws IOException, InterruptedException {
        String key = apiKey;
        if (key == null) {
            return encyclopedia.lookup(term, categories);
        }
        InfoProvider claude = claudeEndpoint == null ? new ClaudeInfoProvider(key)
                : new ClaudeInfoProvider(key, claudeEndpoint);
        try {
            Optional<InfoResult> answer = claude.lookup(term, categories);
            if (answer.isPresent()) {
                return answer;
            }
        } catch (IOException e) {
            Optional<InfoResult> fallback = encyclopedia.lookup(term, categories);
            if (fallback.isEmpty()) {
                // nothing to show instead: let the user see why the model did not answer
                throw e;
            }
            return fallback.map(result -> result.withNote("Dotaz na model se nezdařil – " + e.getMessage()
                    + " Výsledek je z Wikipedie."));
        }
        return encyclopedia.lookup(term, categories)
                .map(result -> result.withNote("Model název nepoznal, výsledek je z Wikipedie."));
    }

    @Override
    public String describe() {
        return apiKey == null ? encyclopedia.describe() : new ClaudeInfoProvider(apiKey).describe();
    }
}
