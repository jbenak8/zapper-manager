package cz.jbenak.zapperdbmanager.service;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Tries to tell from a name and a short description whether it is a virus, a bacterium, a toxin or a disease.
 * It is a guess based on typical words (Czech, English and Latin); whatever is mentioned first wins, because
 * descriptions start with what the thing is ("... je rod virů", "... je onemocnění způsobené virem").
 */
public final class CategoryGuesser {

    private static final int MIN_WORD_LENGTH = 3;

    /**
     * Typical shapes of the words of one kind. Words are compared in lower case and without diacritics.
     *
     * @param exact         whole words
     * @param starts        beginnings of words
     * @param contains      parts found anywhere in a word
     * @param ends          endings of words
     * @param minEndingWord shortest word whose ending counts (short words end like that by chance)
     * @param excluded      words which look like the kind but are something else
     */
    private record Clues(Set<String> exact, List<String> starts, List<String> contains, List<String> ends,
                         int minEndingWord, Set<String> excluded) {

        boolean match(String word) {
            if (excluded.contains(word)) {
                return false;
            }
            return exact.contains(word)
                    || starts.stream().anyMatch(word::startsWith)
                    || contains.stream().anyMatch(word::contains)
                    || hasEnding(word);
        }

        private boolean hasEnding(String word) {
            return word.length() >= minEndingWord && ends.stream().anyMatch(word::endsWith);
        }
    }

    /** Kinds the guesser can recognise; the names match the default categories of the program. */
    public enum Kind {
        VIRUS("Vir", new Clues(Set.of("vir"),
                List.of("virus", "viry", "viru", "virov", "viral"),
                List.of("virus", "virid"),
                List.of("viry", "viru", "vir"), 6, Set.of())),
        BACTERIUM("Bakterie", new Clues(Set.of(),
                List.of("bakteri", "bacteri", "bacil", "spirochet"),
                List.of("bacter", "bacill", "coccus", "cocci"),
                List.of("kok", "koky", "koku"), 7, Set.of())),
        TOXIN("Toxin", new Clues(Set.of("jed", "jedy", "jedu"),
                List.of("poison", "otrav"),
                List.of("toxin"),
                List.of(), 0, Set.of())),
        // gingivitida, hepatitis, borelioza, toxoplasmosis - but not sugars and the like
        DISEASE("Choroba", new Clues(Set.of(),
                List.of("onemocn", "nemoc", "chorob", "syndrom", "zanet", "infekc", "infect", "disease", "disorder",
                        "inflammation", "porucha", "poruchy"),
                List.of(),
                List.of("itida", "itidy", "itis", "oza", "ozy", "ozu", "osis"), 7,
                Set.of("glukoza", "glukozy", "glukozu", "fruktoza", "laktoza", "sacharoza", "celuloza", "galaktoza",
                        "dextroza", "maltoza", "diagnosis", "prognosis", "diagnoza", "diagnozy", "diagnozu",
                        "prognoza", "symbioza", "symbiozy", "hypnoza", "osmoza")));

        private final String categoryName;
        private final Clues clues;

        Kind(String categoryName, Clues clues) {
            this.categoryName = categoryName;
            this.clues = clues;
        }

        /** @return name of the default category for this kind. */
        public String getCategoryName() {
            return categoryName;
        }
    }

    private CategoryGuesser() {
    }

    /**
     * @param name        name of the row
     * @param description looked-up description, may be {@code null}
     * @return the kind mentioned first in the name and the description
     */
    public static Optional<Kind> guess(String name, String description) {
        String text = Formats.normalize((name == null ? "" : name) + " " + (description == null ? "" : description));
        for (String word : text.split("[^a-z0-9]+")) {
            Optional<Kind> kind = kindOf(word);
            if (kind.isPresent()) {
                return kind;
            }
        }
        return Optional.empty();
    }

    private static Optional<Kind> kindOf(String word) {
        if (word.length() < MIN_WORD_LENGTH) {
            return Optional.empty();
        }
        for (Kind kind : Kind.values()) {
            if (kind.clues.match(word)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
