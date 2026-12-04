package cz.jbenak.zapperdbmanager.service;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Source of brief information about a name (a pathogen, a disease, ...). Implementations talk to an online
 * service, so they must be called off the user interface thread.
 */
public interface InfoProvider {

    /**
     * What was found.
     *
     * @param summary           one or two sentences about the thing
     * @param sourceTitle       human readable source, e.g. "Wikipedie: Adenoviry"
     * @param sourceUrl         address where the information comes from, may be {@code null}
     * @param suggestedCategory name of the category the source proposes, {@code null} when it proposes none
     * @param note              remark for the user about how the result was obtained, may be {@code null}
     */
    record InfoResult(String summary, String sourceTitle, String sourceUrl, String suggestedCategory, String note) {

        public InfoResult withNote(String newNote) {
            return new InfoResult(summary, sourceTitle, sourceUrl, suggestedCategory, newNote);
        }
    }

    /**
     * @param term       what to look for, usually the name of a row
     * @param categories names of the categories the thing may be put into
     * @return what was found; empty when the source knows nothing suitable
     * @throws IOException          when the service cannot be reached or answers with an error
     * @throws InterruptedException when the waiting thread was interrupted
     */
    Optional<InfoResult> lookup(String term, List<String> categories) throws IOException, InterruptedException;

    /**
     * @return one sentence for the user saying where the searched term is sent.
     */
    String describe();
}
