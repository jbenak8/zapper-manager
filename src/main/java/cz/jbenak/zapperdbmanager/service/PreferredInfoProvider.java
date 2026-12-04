package cz.jbenak.zapperdbmanager.service;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Chooses the source of information: a language model when one is set, otherwise Wikipedia. Wikipedia also
 * steps in when the model does not know the name or its service fails.
 */
public final class PreferredInfoProvider implements InfoProvider {

    private final InfoProvider encyclopedia;
    private volatile InfoProvider model;

    public PreferredInfoProvider(InfoProvider encyclopedia) {
        this.encyclopedia = encyclopedia;
    }

    /**
     * Sets the model service asked first; {@code null} switches to Wikipedia only.
     */
    public void setModel(InfoProvider model) {
        this.model = model;
    }

    public boolean usesModel() {
        return model != null;
    }

    @Override
    public Optional<InfoResult> lookup(String term, List<String> categories)
            throws IOException, InterruptedException {
        InfoProvider asked = model;
        if (asked == null) {
            return encyclopedia.lookup(term, categories);
        }
        try {
            Optional<InfoResult> answer = asked.lookup(term, categories);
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
        InfoProvider asked = model;
        return asked == null ? encyclopedia.describe() : asked.describe();
    }
}
