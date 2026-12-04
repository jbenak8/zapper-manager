package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.document.Annotation;
import cz.jbenak.zapperdbmanager.document.CaflDocument;
import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Full-text search across all opened documents, optionally restricted to one category.
 * <p>
 * The query is split to words and every word has to be found (ignoring case and diacritics) in the name of the
 * group/program, in the name of the pathogen or in its frequency. When the group name alone matches all words,
 * the whole group is returned. With a category filter only rows of that category are returned; a group of the
 * chosen category is returned with all its items. An empty query with a category filter lists everything of
 * that category.
 */
public final class SearchService {

    /**
     * One matching pathogen or subprogram.
     *
     * @param itemIndex position of the item in its group
     * @param item      the {@link Pathogen} or {@link Subprogram}
     */
    public record ItemHit(int itemIndex, Object item, String name, String frequency, String duration) {
    }

    /**
     * Group or program with at least one match.
     *
     * @param groupIndex  position of the group in its document
     * @param group       the {@link Group} or {@link Program}
     * @param nameMatched true when the group itself matches the query and the category filter
     * @param totalItems  number of all items of the group
     * @param items       matching items
     */
    public record GroupHit(FrequencyDocument document, int groupIndex, Object group, String name,
                           boolean nameMatched, int totalItems, List<ItemHit> items) {

        /** @return true when all items of the group are among the matches. */
        public boolean isWholeGroup() {
            return items.size() == totalItems;
        }
    }

    public record SearchResult(String query, List<GroupHit> groups, int itemCount, int fileCount) {

        public boolean isEmpty() {
            return groups.isEmpty();
        }
    }

    private SearchService() {
    }

    public static SearchResult search(List<? extends FrequencyDocument> documents, String query) {
        return search(documents, query, CategoryFilter.ALL);
    }

    public static SearchResult search(List<? extends FrequencyDocument> documents, String query,
                                      CategoryFilter filter) {
        String normalized = Formats.normalize(query).strip();
        String[] words = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        List<GroupHit> hits = new ArrayList<>();
        if (words.length > 0 || !filter.isAll()) {
            for (FrequencyDocument document : documents) {
                switch (document) {
                    case EtdflDocument etdfl -> searchEtdfl(etdfl, words, filter, hits);
                    case CaflDocument cafl -> searchCafl(cafl, words, filter, hits);
                }
            }
        }
        int itemCount = 0;
        Map<FrequencyDocument, Boolean> files = new IdentityHashMap<>();
        for (GroupHit hit : hits) {
            itemCount += hit.items().size();
            files.put(hit.document(), Boolean.TRUE);
        }
        return new SearchResult(query, hits, itemCount, files.size());
    }

    private static void searchEtdfl(EtdflDocument document, String[] words, CategoryFilter filter,
                                    List<GroupHit> hits) {
        List<Group> groups = document.getGroups();
        for (int g = 0; g < groups.size(); g++) {
            Group group = groups.get(g);
            boolean groupPasses = filter.matches(categoryOf(document, group));
            boolean nameMatched = groupPasses && containsAll(Formats.normalize(group.getName()), words);
            List<ItemHit> items = matchingPathogens(document, group, words, filter, groupPasses);
            if (nameMatched || !items.isEmpty()) {
                hits.add(new GroupHit(document, g, group, group.getName(), nameMatched,
                        group.getPathogens().size(), items));
            }
        }
    }

    /**
     * @param groupPasses whether the group itself passes the category filter
     * @return pathogens of the group matching the words and the category filter
     */
    private static List<ItemHit> matchingPathogens(EtdflDocument document, Group group, String[] words,
                                                   CategoryFilter filter, boolean groupPasses) {
        String groupName = Formats.normalize(group.getName());
        boolean textMatchesGroup = containsAll(groupName, words);
        // a group of the wanted category brings all its items along
        boolean wholeByCategory = filter.isCategory() && groupPasses;
        List<Pathogen> pathogens = group.getPathogens();
        List<ItemHit> items = new ArrayList<>();
        for (int i = 0; i < pathogens.size(); i++) {
            Pathogen pathogen = pathogens.get(i);
            String frequency = Formats.frequency(pathogen);
            boolean categoryPasses = wholeByCategory || filter.matches(categoryOf(document, pathogen));
            if (categoryPasses && (textMatchesGroup || containsAll(groupName + " "
                    + Formats.normalize(pathogen.getName()) + " " + Formats.normalize(frequency), words))) {
                items.add(new ItemHit(i, pathogen, pathogen.getName(), frequency, Formats.duration(pathogen)));
            }
        }
        return items;
    }

    private static void searchCafl(CaflDocument document, String[] words, CategoryFilter filter,
                                   List<GroupHit> hits) {
        List<Program> programs = document.getPrograms();
        for (int p = 0; p < programs.size(); p++) {
            Program program = programs.get(p);
            // subprograms have no name and therefore no category of their own: the program decides
            if (!filter.matches(categoryOf(document, program))) {
                continue;
            }
            String programName = Formats.normalize(program.getName());
            boolean nameMatched = containsAll(programName, words);
            List<Subprogram> subprograms = program.getSubprograms();
            List<ItemHit> items = new ArrayList<>();
            for (int i = 0; i < subprograms.size(); i++) {
                Subprogram subprogram = subprograms.get(i);
                String frequency = Formats.frequency(subprogram);
                // the plain value in Hz is searchable as well, e.g. "2720" finds "2.72 kHz"
                if (nameMatched || containsAll(programName + " " + Formats.normalize(frequency) + " "
                        + Formats.hertz(subprogram.getFrequencyHzStart()) + " "
                        + Formats.hertz(subprogram.getFrequencyHzEnd()), words)) {
                    items.add(new ItemHit(i, subprogram, program.getName(), frequency,
                            Formats.duration(0, subprogram.getDurationMins(), 0)));
                }
            }
            if (nameMatched || !items.isEmpty()) {
                hits.add(new GroupHit(document, p, program, program.getName(), nameMatched, subprograms.size(), items));
            }
        }
    }

    private static Long categoryOf(FrequencyDocument document, Object element) {
        Annotation annotation = document.getAnnotation(element);
        return annotation == null ? null : annotation.getCategoryId();
    }

    private static boolean containsAll(String text, String[] words) {
        for (String word : words) {
            if (!text.contains(word)) {
                return false;
            }
        }
        return true;
    }
}
