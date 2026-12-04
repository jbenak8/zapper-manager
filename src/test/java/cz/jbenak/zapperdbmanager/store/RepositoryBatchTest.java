package cz.jbenak.zapperdbmanager.store;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rows written to the program database in batches have to come back exactly as they were stored.
 */
class RepositoryBatchTest {

    private static final String FILE = "Vlastni.txt";
    private static final String UPDATED = "2026-12-04T22:00:00";

    @Test
    void defaultCategoriesAreCreatedInOrder() throws SQLException {
        try (AppDatabase database = AppDatabase.inMemory()) {
            List<String> names = new CategoryRepository(database).findAll().stream().map(Category::name).toList();
            assertEquals(List.of("Vir", "Bakterie", "Toxin", "Choroba", "Stimulace", "Regenerace", "Osobní",
                    "Ostatní"), names);
        }
    }

    @Test
    void severalCategoriesAreUpdatedAtOnce() throws SQLException {
        try (AppDatabase database = AppDatabase.inMemory()) {
            CategoryRepository repository = new CategoryRepository(database);
            List<Category> categories = repository.findAll();
            List<Category> reversed = new ArrayList<>();
            for (int i = 0; i < categories.size(); i++) {
                Category category = categories.get(categories.size() - 1 - i);
                reversed.add(category.withPosition(i).withName(category.name() + " 2").withColor("#00000" + i));
            }
            repository.update(reversed);
            assertEquals(reversed, repository.findAll());
        }
    }

    @Test
    void rowsWithAndWithoutCategoryAreStoredTogether() throws SQLException {
        try (AppDatabase database = AppDatabase.inMemory()) {
            long virus = new CategoryRepository(database).findAll().get(0).id();
            AnnotationRepository repository = new AnnotationRepository(database);
            List<AnnotationRow> rows = List.of(
                    new AnnotationRow(FILE, 2, "Adenovirus", virus, "Běžný virus.", "Wikipedie", UPDATED),
                    new AnnotationRow(FILE, 5, "Borrelia", null, "Bakterie.", null, UPDATED),
                    new AnnotationRow(FILE, 9, "Herpes", virus, null, null, UPDATED),
                    new AnnotationRow(FILE, 12, "Candida", null, "Kvasinka.", "Wikipedie", UPDATED));
            repository.replaceFile(FILE, rows);
            assertEquals(rows, repository.findByFile(FILE));
            assertEquals(2, repository.countByCategory(virus));

            List<AnnotationRow> fewer = rows.subList(1, 3);
            repository.replaceFile(FILE, fewer);
            assertEquals(fewer, repository.findByFile(FILE));

            repository.replaceFile(FILE, List.of());
            assertEquals(List.of(), repository.findByFile(FILE));
        }
    }
}
