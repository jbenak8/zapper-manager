package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.document.Annotation;
import cz.jbenak.zapperdbmanager.document.CaflDocument;
import cz.jbenak.zapperdbmanager.document.DocumentReader;
import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.store.AnnotationRepository;
import cz.jbenak.zapperdbmanager.store.AnnotationRow;
import cz.jbenak.zapperdbmanager.store.AppDatabase;
import cz.jbenak.zapperdbmanager.store.Category;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnnotationServiceTest {

    private static final String FILE = String.join("\r\n",
            "[Herpesvirus]",
            "HERPESVIRUS\t\t550.000\t0\tHz\t0\t5\t0",
            "HERPESVIRUS\t\t291.250\t0\tkHz\t0\t5\t0",
            "[Zanet dasni]",
            "Zanet\t\t728.000\t0\tHz\t0\t3\t0",
            "[STOP]", "");

    @TempDir
    Path folder;

    private Path databaseFile;
    private AnnotationService service;

    @BeforeEach
    void open() {
        databaseFile = folder.resolve("data").resolve("test.db");
        service = AnnotationService.open(databaseFile);
    }

    @AfterEach
    void close() {
        service.close();
    }

    private static EtdflDocument load(String name, String content) throws Exception {
        EtdflDocument document = (EtdflDocument) DocumentReader.parse(content.getBytes(StandardCharsets.UTF_8));
        // a document read from a file: annotations refer to the name of that file
        document.setPath(Path.of(name));
        return document;
    }

    private void reopen() {
        service.close();
        service = AnnotationService.open(databaseFile);
    }

    private Category category(String name) {
        Category category = service.findCategoryByName(name);
        assertNotNull(category, name);
        return category;
    }

    // ---------------------------------------------------------------------------------------------- categories

    @Test
    void newDatabaseContainsTheDefaultCategories() {
        assertTrue(service.isPersistent());
        assertTrue(Files.exists(databaseFile));
        assertEquals(List.of("Vir", "Bakterie", "Toxin", "Choroba", "Stimulace", "Regenerace", "Osobní", "Ostatní"),
                service.getCategories().stream().map(Category::name).toList());
    }

    @Test
    void categoriesCanBeAddedRenamedRecolouredReorderedAndDeleted() {
        Category parasite = service.addCategory(" Parazit ", "#123456");
        assertEquals("Parazit", parasite.name());
        assertEquals(9, service.getCategories().size());
        assertEquals("Kategorie s tímto názvem už existuje.", service.validateCategoryName("parazit", null));
        assertEquals("Kategorie s tímto názvem už existuje.", service.validateCategoryName("OSOBNI", null));
        assertNull(service.validateCategoryName("Parazit", parasite));
        assertNotNull(service.validateCategoryName("  ", null));

        service.updateCategory(parasite.withName("Parazité").withColor("#ABCDEF"));
        service.moveCategory(category("Parazité"), -1);
        service.deleteCategory(category("Toxin"), List.of());
        reopen();

        List<Category> stored = service.getCategories();
        assertEquals(List.of("Vir", "Bakterie", "Choroba", "Stimulace", "Regenerace", "Osobní", "Parazité", "Ostatní"),
                stored.stream().map(Category::name).toList());
        assertEquals("#ABCDEF", category("Parazité").color());
        // deleting everything is respected: the defaults are created only together with the database
        for (Category category : List.copyOf(stored)) {
            service.deleteCategory(category, List.of());
        }
        reopen();
        assertTrue(service.getCategories().isEmpty());
    }

    @Test
    void olderDatabaseIsUpgradedWithoutLosingData() throws Exception {
        service.addCategory("Parazit", "#123456");
        service.close();
        // put the file back to the first layout: no settings table yet
        try (java.sql.Connection connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + databaseFile);
             java.sql.Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE setting");
            statement.execute("PRAGMA user_version = 1");
        }

        service = AnnotationService.open(databaseFile);

        assertTrue(service.isPersistent());
        assertEquals(9, service.getCategories().size());
        assertNull(service.getSetting("claude.api.key"));
        service.setSetting("claude.api.key", " sk-ant-test ");
        reopen();
        assertEquals("sk-ant-test", service.getSetting("claude.api.key"));
        service.setSetting("claude.api.key", "  ");
        assertNull(service.getSetting("claude.api.key"));
    }

    // ------------------------------------------------------------------------------------- rows of a document

    @Test
    void annotationsAreStoredWithFileNameAndLineAndComeBackAfterReload() throws Exception {
        EtdflDocument document = load("Vlastni.txt", FILE);
        Group herpes = document.getGroups().get(0);
        Pathogen second = herpes.getPathogens().get(1);
        service.setCategory(document, List.of(herpes, second), category("Vir"));
        service.storeInfo(document, document.getGroups().get(1), "Zánět dásní je infekce.", "Wikipedie: Zánět dásní",
                category("Choroba"));

        try (AppDatabase database = AppDatabase.open(databaseFile)) {
            List<AnnotationRow> rows = new AnnotationRepository(database).findByFile("vlastni.TXT");
            assertEquals(List.of(1, 3, 4), rows.stream().map(AnnotationRow::lineNumber).toList());
            assertEquals(List.of("Herpesvirus", "HERPESVIRUS", "Zanet dasni"),
                    rows.stream().map(AnnotationRow::name).toList());
            assertEquals("Zánět dásní je infekce.", rows.get(2).info());
        }

        reopen();
        EtdflDocument reloaded = load("Vlastni.txt", FILE);
        service.attach(reloaded);
        assertEquals("Vir", service.categoryOf(reloaded, reloaded.getGroups().get(0)).name());
        assertNull(service.categoryOf(reloaded, reloaded.getGroups().get(0).getPathogens().get(0)));
        assertEquals("Vir", service.categoryOf(reloaded, reloaded.getGroups().get(0).getPathogens().get(1)).name());
        Annotation disease = reloaded.getAnnotation(reloaded.getGroups().get(1));
        assertEquals("Zánět dásní je infekce.", disease.getInfo());
        assertEquals("Wikipedie: Zánět dásní", disease.getInfoSource());
        assertFalse(reloaded.isDirty());

        // another file of the same content has nothing
        EtdflDocument other = load("Jiny.txt", FILE);
        service.attach(other);
        assertTrue(other.getAnnotations().isEmpty());
    }

    @Test
    void annotationsFollowRowsWhenLinesShiftOutsideOfTheProgram() throws Exception {
        EtdflDocument document = load("Vlastni.txt", FILE);
        service.setCategory(document, List.of(document.getGroups().get(1)), category("Choroba"));

        // somebody inserted two lines at the beginning of the file in another editor
        EtdflDocument changed = load("Vlastni.txt", "[Novy]\r\nNovy\t\t1.000\t0\tHz\t0\t1\t0\r\n" + FILE);
        service.attach(changed);

        assertEquals("Choroba", service.categoryOf(changed, changed.getGroups().get(2)).name());
        try (AppDatabase database = AppDatabase.open(databaseFile)) {
            List<AnnotationRow> rows = new AnnotationRepository(database).findByFile("Vlastni.txt");
            assertEquals(1, rows.size());
            assertEquals(6, rows.get(0).lineNumber());
        }
    }

    @Test
    void lookedUpInformationSpreadsToRowsOfTheSameNameOnly() throws Exception {
        EtdflDocument document = load("Vlastni.txt", FILE);
        Group herpes = document.getGroups().get(0);
        Pathogen first = herpes.getPathogens().get(0);
        Pathogen second = herpes.getPathogens().get(1);
        service.setCategory(document, List.of(second), category("Osobní"));

        service.storeInfo(document, first, "Herpesviry jsou DNA viry.", "Wikipedie: Herpesviry", category("Vir"));

        assertEquals("Herpesviry jsou DNA viry.", document.getAnnotation(second).getInfo());
        // the category chosen by hand is not overwritten
        assertEquals("Osobní", service.categoryOf(document, second).name());
        // the group header has the same name (ignoring case), the other group has not
        assertEquals("Vir", service.categoryOf(document, herpes).name());
        assertNull(document.getAnnotation(document.getGroups().get(1).getPathogens().get(0)));
        assertFalse(document.isDirty());

        assertEquals("Herpesviry jsou DNA viry.", service.findKnown("herpesvirus").orElseThrow().info());
        assertTrue(service.findKnown("Neznamy").isEmpty());
    }

    @Test
    void rowsCopiedElsewhereInheritWhatIsKnownAboutTheirName() throws Exception {
        EtdflDocument source = load("Vlastni.txt", FILE);
        service.storeInfo(source, source.getGroups().get(0), "Herpesviry jsou DNA viry.", "Wikipedie", category("Vir"));

        EtdflDocument catalog = new EtdflDocument();
        catalog.setName("Katalog.txt");
        catalog.touch();
        CatalogService.add(catalog, List.of(CatalogConverter.copyOf(source.getGroups().get(0)),
                CatalogConverter.copyOf(source.getGroups().get(1))), null);
        List<Object> added = new java.util.ArrayList<>();
        catalog.forEachNamedElement((element, name, line, group) -> added.add(element));

        assertEquals(3, service.inheritByName(catalog, added));
        assertEquals("Vir", service.categoryOf(catalog, catalog.getGroups().get(0)).name());
        assertEquals("Herpesviry jsou DNA viry.",
                catalog.getAnnotation(catalog.getGroups().get(0).getPathogens().get(1)).getInfo());
        assertNull(catalog.getAnnotation(catalog.getGroups().get(1)));
    }

    @Test
    void annotationsOfRowsRemovedInAnUnsavedSessionSurviveDiscardingTheChanges() throws Exception {
        EtdflDocument document = load("Vlastni.txt", FILE);
        Group disease = document.getGroups().get(1);
        service.setCategory(document, List.of(disease), category("Choroba"));

        // the group is removed but the file is not saved; another annotation is stored meanwhile
        document.getGroups().remove(1);
        document.touch();
        service.setCategory(document, List.of(document.getGroups().get(0)), category("Vir"));

        EtdflDocument fromDisk = load("Vlastni.txt", FILE);
        service.attach(fromDisk);
        assertEquals("Choroba", service.categoryOf(fromDisk, fromDisk.getGroups().get(1)).name());
        assertEquals("Vir", service.categoryOf(fromDisk, fromDisk.getGroups().get(0)).name());

        // once the file is saved without the group, its annotation is gone
        fromDisk.getGroups().remove(1);
        fromDisk.markSaved(Path.of("Vlastni.txt"));
        service.persist(fromDisk);
        EtdflDocument again = load("Vlastni.txt", FILE);
        service.attach(again);
        assertNull(service.categoryOf(again, again.getGroups().get(1)));
    }

    @Test
    void editedRowKeepsItsCategoryAndLosesInformationWhenRenamed() throws Exception {
        EtdflDocument document = load("Vlastni.txt", FILE);
        Group group = document.getGroups().get(1);
        Pathogen original = group.getPathogens().get(0);
        service.storeInfo(document, original, "Zánět je obranná reakce.", "Wikipedie", category("Choroba"));

        Pathogen sameName = CatalogConverter.copyOf(original);
        sameName.setDurationMins(9);
        group.getPathogens().set(0, sameName);
        service.transfer(document, original, sameName);
        assertEquals("Zánět je obranná reakce.", document.getAnnotation(sameName).getInfo());

        Pathogen renamed = CatalogConverter.copyOf(sameName);
        renamed.setName("Gingivitida");
        group.getPathogens().set(0, renamed);
        service.transfer(document, sameName, renamed);
        assertNull(document.getAnnotation(renamed).getInfo());
        assertEquals("Choroba", service.categoryOf(document, renamed).name());
    }

    @Test
    void deletingCategoryClearsItEverywhere() throws Exception {
        EtdflDocument document = load("Vlastni.txt", FILE);
        Category virus = category("Vir");
        service.setCategory(document, List.of(document.getGroups().get(0)), virus);
        assertEquals(1, service.countUsages(virus));

        service.deleteCategory(virus, List.of(document));

        assertNull(service.categoryOf(document, document.getGroups().get(0)));
        EtdflDocument reloaded = load("Vlastni.txt", FILE);
        service.attach(reloaded);
        assertNull(service.categoryOf(reloaded, reloaded.getGroups().get(0)));
    }

    @Test
    void programsOfCaflFilesAreAnnotatedByTheirHeaderLine() throws Exception {
        CaflDocument document = (CaflDocument) DocumentReader.parse(String.join("\r\n",
                "0,ACIDOZA,2", "#,0,19000,21000,17,0,10,0,0", "#,1,2720000,2720000,10,0,10,0,0",
                "1,ADENOVIRUS,1", "#,0,391000000,394000000,10,0,10,0,0", "").getBytes(StandardCharsets.UTF_8));
        document.setPath(Path.of("Power116"));
        service.setCategory(document, List.of(document.getPrograms().get(1)), category("Vir"));

        try (AppDatabase database = AppDatabase.open(databaseFile)) {
            AnnotationRow row = new AnnotationRepository(database).findByFile("Power116").get(0);
            assertEquals(4, row.lineNumber());
            assertEquals("ADENOVIRUS", row.name());
        }
    }

    @Test
    void searchCanBeRestrictedToCategory() throws Exception {
        EtdflDocument document = load("Vlastni.txt", FILE);
        Category virus = category("Vir");
        Category disease = category("Choroba");
        service.setCategory(document, List.of(document.getGroups().get(0).getPathogens().get(1)), virus);
        service.setCategory(document, List.of(document.getGroups().get(1)), disease);
        List<EtdflDocument> documents = List.of(document);

        // one pathogen of the category inside of a group without it
        SearchService.SearchResult viruses = SearchService.search(documents, "", CategoryFilter.of(virus.id()));
        assertEquals(1, viruses.groups().size());
        assertFalse(viruses.groups().get(0).nameMatched());
        assertEquals(List.of(1), viruses.groups().get(0).items().stream().map(SearchService.ItemHit::itemIndex).toList());

        // a group of the category comes with all its items
        SearchService.SearchResult diseases = SearchService.search(documents, "", CategoryFilter.of(disease.id()));
        assertEquals(1, diseases.groups().size());
        assertTrue(diseases.groups().get(0).nameMatched());
        assertTrue(diseases.groups().get(0).isWholeGroup());

        // text and category together; rows without a category
        assertTrue(SearchService.search(documents, "zanet", CategoryFilter.of(virus.id())).isEmpty());
        assertEquals(1, SearchService.search(documents, "550", CategoryFilter.UNCATEGORIZED).itemCount());
        SearchService.SearchResult rest = SearchService.search(documents, "", CategoryFilter.UNCATEGORIZED);
        assertEquals(2, rest.groups().size());
        assertEquals(2, rest.itemCount());
        assertTrue(SearchService.search(documents, "", CategoryFilter.ALL).isEmpty());
    }
}
