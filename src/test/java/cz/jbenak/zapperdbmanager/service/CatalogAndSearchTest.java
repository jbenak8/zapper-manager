package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.document.CaflDocument;
import cz.jbenak.zapperdbmanager.document.DocumentReader;
import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.service.SearchService.GroupHit;
import cz.jbenak.zapperdbmanager.service.SearchService.SearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogAndSearchTest {

    private EtdflDocument pathogens;
    private CaflDocument programs;
    private List<FrequencyDocument> documents;

    @BeforeEach
    void load() throws Exception {
        pathogens = (EtdflDocument) DocumentReader.parse(String.join("\r\n",
                "[Herpesvirus]",
                "HERPESVIRUS\t\t550.000\t0\tHz\t0\t5\t0",
                "HERPESVIRUS\t\t291.250\t0\tkHz\t0\t5\t0",
                "[Zánět dásní]",
                "Zanet\t\t728.000\t0\tHz\t0\t3\t0",
                "Zanet\t\t728.000\t0\tHz\t0\t3\t0",
                "[STOP]", "").getBytes(StandardCharsets.UTF_8));
        programs = (CaflDocument) DocumentReader.parse(String.join("\r\n",
                "0,ACIDOZA,2",
                "#,0,19000,21000,17,0,10,0,0",
                "#,1,2720000,2720000,10,0,10,0,0",
                "1,ADENOVIRUS,1",
                "#,0,391000000,394000000,10,0,10,0,0",
                "").getBytes(StandardCharsets.UTF_8));
        documents = List.of(pathogens, programs);
    }

    // ---------------------------------------------------------------------------------------------- searching

    @Test
    void groupNameMatchReturnsWholeGroup() {
        SearchResult result = SearchService.search(documents, "herpes");

        assertEquals(1, result.groups().size());
        GroupHit hit = result.groups().get(0);
        assertTrue(hit.nameMatched());
        assertSame(pathogens.getGroups().get(0), hit.group());
        assertEquals(2, hit.items().size());
        assertEquals(1, result.fileCount());
    }

    @Test
    void searchIgnoresCaseAndDiacritics() {
        assertEquals(1, SearchService.search(documents, "ZANET DASNI").groups().size());
        assertEquals(1, SearchService.search(documents, "zánět").groups().size());
    }

    @Test
    void allWordsMustMatchAcrossGroupItemAndFrequency() {
        SearchResult result = SearchService.search(documents, "herpes 291");

        assertEquals(1, result.groups().size());
        GroupHit hit = result.groups().get(0);
        assertFalse(hit.nameMatched());
        assertEquals(1, hit.items().size());
        assertEquals(1, hit.items().get(0).itemIndex());
        assertEquals("291.250 kHz", hit.items().get(0).frequency());
    }

    @Test
    void frequenciesAreSearchedInAllFiles() {
        // 2720 Hz is shown as 2.72 kHz but can be searched by its plain value as well
        SearchResult result = SearchService.search(documents, "2720");

        assertEquals(1, result.groups().size());
        assertSame(programs.getPrograms().get(0), result.groups().get(0).group());
        assertEquals(1, result.groups().get(0).items().get(0).itemIndex());
        assertTrue(SearchService.search(documents, "   ").isEmpty());
        assertTrue(SearchService.search(documents, "nothing like this").isEmpty());
    }

    // ---------------------------------------------------------------------------------------------- converting

    @Test
    void programIsConvertedToGroupOfPathogens() {
        Program acidosis = programs.getPrograms().get(0);
        Group group = CatalogConverter.toGroup(acidosis);

        assertEquals("ACIDOZA", group.getName());
        // 19–21 Hz in 17 minutes: one step per second
        assertEquals("ACIDOZA\t19.000\t21.000\t0.002\tHz\t0\t17\t0", group.getPathogens().get(0).toFileFormattedString());
        // constant 2720 Hz becomes 2.720 kHz, the file format keeps frequencies below 1000
        assertEquals("ACIDOZA\t\t2.720\t0\tkHz\t0\t10\t0", group.getPathogens().get(1).toFileFormattedString());

        Group adenovirus = CatalogConverter.toGroup(programs.getPrograms().get(1));
        assertEquals("ADENOVIRUS\t391.000\t394.000\t0.005\tkHz\t0\t10\t0",
                adenovirus.getPathogens().get(0).toFileFormattedString());
    }

    @Test
    void longDurationIsSplitToHoursAndMinutes() {
        Program program = programs.getPrograms().get(0);
        program.getSubprograms().get(1).setDurationMins(135);
        Pathogen pathogen = CatalogConverter.toPathogen("X", program.getSubprograms().get(1));

        assertEquals(2, pathogen.getDurationHours());
        assertEquals(15, pathogen.getDurationMins());
    }

    // ------------------------------------------------------------------------------------------------ catalog

    @Test
    void blocksKeepTheirGroupsAndAreCopied() {
        EtdflDocument catalog = new EtdflDocument();
        Group source = pathogens.getGroups().get(1);

        CatalogService.AddResult first = CatalogService.add(catalog, List.of(CatalogConverter.copyOf(source)), null);
        CatalogService.AddResult second = CatalogService.add(catalog,
                List.of(CatalogConverter.groupOf("zánět dásní ", source.getPathogens().subList(0, 1))), null);

        assertEquals(new CatalogService.AddResult(1, 2), first);
        // same group name (ignoring case and spaces): appended, repeated lines are kept
        assertEquals(new CatalogService.AddResult(0, 1), second);
        assertEquals(1, catalog.getGroupCount());
        assertEquals(3, catalog.getItemCount());
        assertTrue(catalog.isDirty());
        assertNotSame(source.getPathogens().get(0), catalog.getGroups().get(0).getPathogens().get(0));
    }

    @Test
    void blocksCanBeMergedIntoOneNamedGroup() {
        EtdflDocument catalog = new EtdflDocument();
        List<Group> blocks = List.of(CatalogConverter.copyOf(pathogens.getGroups().get(0)),
                CatalogConverter.toGroup(programs.getPrograms().get(1)));

        CatalogService.AddResult result = CatalogService.add(catalog, blocks, "Moje sada");

        assertEquals(new CatalogService.AddResult(1, 3), result);
        assertEquals("Moje sada", catalog.getGroups().get(0).getName());
        assertEquals(List.of("[Moje sada]",
                        "HERPESVIRUS\t\t550.000\t0\tHz\t0\t5\t0",
                        "HERPESVIRUS\t\t291.250\t0\tkHz\t0\t5\t0",
                        "ADENOVIRUS\t391.000\t394.000\t0.005\tkHz\t0\t10\t0",
                        "[STOP]"),
                catalog.toLines());
    }
}
