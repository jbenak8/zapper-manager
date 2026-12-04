package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.document.Annotation;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.store.AnnotationRepository;
import cz.jbenak.zapperdbmanager.store.AnnotationRow;
import cz.jbenak.zapperdbmanager.store.AppDatabase;
import cz.jbenak.zapperdbmanager.store.Category;
import cz.jbenak.zapperdbmanager.store.CategoryRepository;
import cz.jbenak.zapperdbmanager.store.SettingRepository;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Categories and looked-up information of the rows of the opened documents.
 * <p>
 * The data live in the program database, outside of the frequency files. In the database every record refers
 * to the name of the file and to the line of the row; in memory the annotations are attached to the row
 * objects, so they follow the rows while a document is being edited, and the references are rewritten whenever
 * the annotations or the file are saved.
 */
public final class AnnotationService {

    private final AppDatabase database;
    private final CategoryRepository categoryRepository;
    private final AnnotationRepository annotationRepository;
    private final SettingRepository settingRepository;
    private final ObservableList<Category> categories = FXCollections.observableArrayList();
    private final boolean persistent;
    private Consumer<String> errorHandler = message -> {
    };

    private AnnotationService(AppDatabase database, boolean persistent) {
        this.database = database;
        this.persistent = persistent;
        this.categoryRepository = new CategoryRepository(database);
        this.annotationRepository = new AnnotationRepository(database);
        this.settingRepository = new SettingRepository(database);
        reloadCategories();
    }

    /**
     * Opens the database in the given file. When that is not possible, the service still works but keeps
     * everything in memory only, see {@link #isPersistent()}.
     */
    public static AnnotationService open(Path file) {
        try {
            return new AnnotationService(AppDatabase.open(file), true);
        } catch (SQLException | RuntimeException e) {
            try {
                return new AnnotationService(AppDatabase.inMemory(), false);
            } catch (SQLException inMemoryFailure) {
                throw new IllegalStateException("Databázi programu nelze otevřít", inMemoryFailure);
            }
        }
    }

    /**
     * @return false when the database file could not be opened and nothing will survive the end of the program.
     */
    public boolean isPersistent() {
        return persistent;
    }

    /**
     * @return file of the database or {@code null} when it is kept in memory only.
     */
    public Path getDatabaseFile() {
        return database.getFile();
    }

    /**
     * Sets where failures of the database are reported (a message for the user).
     */
    public void setErrorHandler(Consumer<String> errorHandler) {
        this.errorHandler = errorHandler;
    }

    // ------------------------------------------------------------------------------------------------ settings

    /**
     * @return value of a setting of the program kept in its database, {@code null} when it is not set.
     */
    public String getSetting(String name) {
        try {
            return settingRepository.find(name).orElse(null);
        } catch (SQLException e) {
            report("Nastavení se nepodařilo načíst", e);
            return null;
        }
    }

    /**
     * Stores a setting of the program; {@code null} or a blank value removes it.
     */
    public void setSetting(String name, String value) {
        try {
            settingRepository.store(name, value);
        } catch (SQLException e) {
            report("Nastavení se nepodařilo uložit", e);
        }
    }

    // ---------------------------------------------------------------------------------------------- categories

    /**
     * @return categories in their order; the list is updated whenever categories change.
     */
    public ObservableList<Category> getCategories() {
        return categories;
    }

    public Category findCategory(Long id) {
        if (id == null) {
            return null;
        }
        for (Category category : categories) {
            if (category.id() == id) {
                return category;
            }
        }
        return null;
    }

    /**
     * @return category of the given name, ignoring case and diacritics, or {@code null}.
     */
    public Category findCategoryByName(String name) {
        String wanted = Formats.normalize(name).strip();
        if (wanted.isEmpty()) {
            return null;
        }
        for (Category category : categories) {
            if (Formats.normalize(category.name()).strip().equals(wanted)) {
                return category;
            }
        }
        return null;
    }

    /**
     * @param editing category being renamed, {@code null} when a new one is being added
     * @return error message for an unacceptable name or {@code null}
     */
    public String validateCategoryName(String name, Category editing) {
        if (name == null || name.isBlank()) {
            return "Zadejte název kategorie.";
        }
        Category existing = findCategoryByName(name);
        if (existing != null && (editing == null || existing.id() != editing.id())) {
            return "Kategorie s tímto názvem už existuje.";
        }
        return null;
    }

    public Category addCategory(String name, String color) {
        Category created = null;
        try {
            created = categoryRepository.insert(name.strip(), color);
        } catch (SQLException e) {
            report("Kategorii se nepodařilo uložit", e);
        }
        reloadCategories();
        return created == null ? null : findCategory(created.id());
    }

    public void updateCategory(Category changed) {
        try {
            categoryRepository.update(List.of(changed.withName(changed.name().strip())));
        } catch (SQLException e) {
            report("Kategorii se nepodařilo uložit", e);
        }
        reloadCategories();
    }

    /**
     * Moves the category up (negative direction) or down in the list.
     */
    public void moveCategory(Category category, int direction) {
        List<Category> ordered = new ArrayList<>(categories);
        int index = -1;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).id() == category.id()) {
                index = i;
            }
        }
        int target = index + (direction < 0 ? -1 : 1);
        if (index < 0 || target < 0 || target >= ordered.size()) {
            return;
        }
        ordered.set(index, ordered.set(target, ordered.get(index)));
        List<Category> renumbered = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            renumbered.add(ordered.get(i).withPosition(i));
        }
        try {
            categoryRepository.update(renumbered);
        } catch (SQLException e) {
            report("Pořadí kategorií se nepodařilo uložit", e);
        }
        reloadCategories();
    }

    /**
     * @return number of stored rows (in all files) having the category.
     */
    public int countUsages(Category category) {
        try {
            return annotationRepository.countByCategory(category.id());
        } catch (SQLException e) {
            report("Databázi se nepodařilo přečíst", e);
            return 0;
        }
    }

    /**
     * Deletes the category. Rows which had it stay without a category, in the database as well as in the
     * given opened documents.
     */
    public void deleteCategory(Category category, Collection<? extends FrequencyDocument> openDocuments) {
        try {
            categoryRepository.delete(category.id());
        } catch (SQLException e) {
            report("Kategorii se nepodařilo smazat", e);
        }
        reloadCategories();
        for (FrequencyDocument document : openDocuments) {
            boolean changed = false;
            for (Annotation annotation : document.getAnnotations().values()) {
                if (annotation.getCategoryId() != null && annotation.getCategoryId() == category.id()) {
                    annotation.setCategoryId(null);
                    changed = true;
                }
            }
            if (changed) {
                document.fireAnnotationsChanged();
            }
        }
    }

    private void reloadCategories() {
        try {
            categories.setAll(categoryRepository.findAll());
        } catch (SQLException e) {
            report("Kategorie se nepodařilo načíst", e);
        }
    }

    // ----------------------------------------------------------------------------------------------- documents

    /**
     * @return category of the given row or {@code null}.
     */
    public Category categoryOf(FrequencyDocument document, Object element) {
        Annotation annotation = document.getAnnotation(element);
        return annotation == null ? null : findCategory(annotation.getCategoryId());
    }

    /**
     * Attaches the stored annotations to the rows of a freshly loaded document. Records are matched by line
     * and name; records whose line no longer fits (the file was changed elsewhere) are matched by name.
     */
    public void attach(FrequencyDocument document) {
        List<AnnotationRow> rows;
        try {
            rows = annotationRepository.findByFile(document.getName());
        } catch (SQLException e) {
            report("Kategorie a informace se nepodařilo načíst", e);
            return;
        }
        List<AnnotationRow> unmatched = attachByLine(document, rows);
        if (!unmatched.isEmpty()) {
            attachByName(document, unmatched);
            // the references were out of date, store them as they are now
            persist(document);
        }
    }

    /**
     * Attaches the records whose line holds a row of the same name.
     *
     * @return the other records, ordered by line
     */
    private List<AnnotationRow> attachByLine(FrequencyDocument document, List<AnnotationRow> rows) {
        Map<Integer, AnnotationRow> byLine = new HashMap<>();
        for (AnnotationRow row : rows) {
            byLine.put(row.lineNumber(), row);
        }
        document.forEachNamedElement((element, name, lineNumber, group) -> {
            AnnotationRow row = byLine.get(lineNumber);
            if (row != null && sameName(row.name(), name)) {
                document.setAnnotation(element, toAnnotation(row));
                byLine.remove(lineNumber);
            }
        });
        List<AnnotationRow> unmatched = new ArrayList<>(byLine.values());
        unmatched.sort(Comparator.comparingInt(AnnotationRow::lineNumber));
        return unmatched;
    }

    /**
     * Gives the records to rows of the same name which have no annotation yet, in the order of the file.
     */
    private void attachByName(FrequencyDocument document, List<AnnotationRow> rows) {
        Map<String, Deque<AnnotationRow>> byName = new HashMap<>();
        for (AnnotationRow row : rows) {
            byName.computeIfAbsent(key(row.name()), unused -> new ArrayDeque<>()).add(row);
        }
        document.forEachNamedElement((element, name, lineNumber, group) -> {
            Deque<AnnotationRow> candidates = byName.get(key(name));
            if (document.getAnnotation(element) == null && candidates != null && !candidates.isEmpty()) {
                document.setAnnotation(element, toAnnotation(candidates.poll()));
            }
        });
    }

    /**
     * Writes the annotations of the document to the database, with the current lines of the rows.
     */
    public void persist(FrequencyDocument document) {
        String fileName = document.getName();
        // a document which was never saved has no file to refer to yet (and its provisional name could
        // collide with an existing file): its annotations stay in memory until the first save
        if (document.getPath() == null || fileName == null || fileName.isBlank()) {
            return;
        }
        String now = Instant.now().toString();
        List<AnnotationRow> rows = new ArrayList<>();
        Map<Object, Boolean> present = new IdentityHashMap<>();
        document.forEachNamedElement((element, name, lineNumber, group) -> {
            present.put(element, Boolean.TRUE);
            Annotation annotation = document.getAnnotation(element);
            if (annotation != null && !annotation.isEmpty()) {
                rows.add(toRow(fileName, lineNumber, name, annotation, now));
            }
        });
        rows.addAll(rowsOfRemovedElements(document, present, now));
        try {
            annotationRepository.replaceFile(fileName, rows);
        } catch (SQLException e) {
            report("Kategorie a informace se nepodařilo uložit", e);
        }
    }

    /**
     * Takes care of the annotations of rows removed from the document. While the file is not saved the rows
     * still exist on the disk, so their annotations are kept (without a line, matched by name later); once
     * the file is saved they are gone for good.
     *
     * @param present rows which are in the document now
     * @return records to store for the removed rows
     */
    private static List<AnnotationRow> rowsOfRemovedElements(FrequencyDocument document, Map<Object, Boolean> present,
                                                              String now) {
        List<Object> removed = new ArrayList<>();
        for (Object element : document.getAnnotations().keySet()) {
            if (!present.containsKey(element)) {
                removed.add(element);
            }
        }
        List<AnnotationRow> rows = new ArrayList<>();
        for (Object element : removed) {
            Annotation annotation = document.getAnnotation(element);
            if (!document.isDirty()) {
                document.setAnnotation(element, null);
            } else if (!annotation.isEmpty() && nameOf(element) != null) {
                rows.add(toRow(document.getName(), -(rows.size() + 1), nameOf(element), annotation, now));
            }
        }
        return rows;
    }

    /**
     * Sets (or with {@code null} clears) the category of the given rows and stores the change.
     */
    public void setCategory(FrequencyDocument document, Collection<?> elements, Category category) {
        String now = Instant.now().toString();
        for (Object element : elements) {
            Annotation annotation = document.annotate(element);
            annotation.setCategoryId(category == null ? null : category.id());
            annotation.setUpdatedAt(now);
        }
        persist(document);
        document.fireAnnotationsChanged();
    }

    /**
     * Stores looked-up information for a row. Other rows of the same name in the same document which have no
     * information yet receive it too (and the category, when they have none): they describe the same thing.
     *
     * @param category category of the row, {@code null} for none
     */
    public void storeInfo(FrequencyDocument document, Object element, String info, String source,
                          Category category) {
        String now = Instant.now().toString();
        Annotation target = document.annotate(element);
        target.setInfo(info);
        target.setInfoSource(target.hasInfo() ? source : null);
        target.setCategoryId(category == null ? null : category.id());
        target.setUpdatedAt(now);
        String name = nameOf(element);
        if (name != null && target.hasInfo()) {
            document.forEachNamedElement((other, otherName, lineNumber, group) -> {
                if (other == element || !sameName(name, otherName)) {
                    return;
                }
                Annotation annotation = document.annotate(other);
                if (!annotation.hasInfo()) {
                    annotation.setInfo(target.getInfo());
                    annotation.setInfoSource(target.getInfoSource());
                    annotation.setUpdatedAt(now);
                }
                if (annotation.getCategoryId() == null && target.getCategoryId() != null) {
                    annotation.setCategoryId(target.getCategoryId());
                    annotation.setUpdatedAt(now);
                }
            });
        }
        persist(document);
        document.fireAnnotationsChanged();
    }

    /**
     * @return what is already stored about the name, in any file.
     */
    public Optional<AnnotationRow> findKnown(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        try {
            return annotationRepository.findLatestByName(name.strip());
        } catch (SQLException e) {
            report("Databázi se nepodařilo přečíst", e);
            return Optional.empty();
        }
    }

    /**
     * Gives the rows which have no annotation yet what is already known about their names. Used for rows
     * copied inside of the program (taken over into a catalog, duplicated, added under a known name).
     *
     * @return number of rows which received something
     */
    public int inheritByName(FrequencyDocument document, Collection<?> elements) {
        // what the document itself knows comes first, then the database (any file)
        Map<String, Annotation> local = knownInDocument(document);
        Map<String, Optional<AnnotationRow>> stored = new HashMap<>();
        String now = Instant.now().toString();
        int inherited = 0;
        for (Object element : elements) {
            Annotation annotation = isAnnotated(document, element) ? null
                    : knownAbout(nameOf(element), local, stored);
            if (annotation != null) {
                annotation.setUpdatedAt(now);
                document.setAnnotation(element, annotation);
                inherited++;
            }
        }
        if (inherited > 0) {
            persist(document);
            document.fireAnnotationsChanged();
        }
        return inherited;
    }

    private static boolean isAnnotated(FrequencyDocument document, Object element) {
        Annotation annotation = document.getAnnotation(element);
        return annotation != null && !annotation.isEmpty();
    }

    /**
     * @return annotations of the rows of the document by name; a row with information wins over one without.
     */
    private static Map<String, Annotation> knownInDocument(FrequencyDocument document) {
        Map<String, Annotation> known = new HashMap<>();
        document.forEachNamedElement((element, name, lineNumber, group) -> {
            Annotation annotation = document.getAnnotation(element);
            boolean annotated = annotation != null && !annotation.isEmpty();
            if (annotated && (annotation.hasInfo() || !known.containsKey(key(name)))) {
                known.put(key(name), annotation);
            }
        });
        return known;
    }

    /**
     * @param local  what the document itself knows, see {@link #knownInDocument}
     * @param stored what was already looked up in the database during this call
     * @return copy of what is known about the name, {@code null} when nothing is
     */
    private Annotation knownAbout(String name, Map<String, Annotation> local,
                                  Map<String, Optional<AnnotationRow>> stored) {
        if (name == null) {
            return null;
        }
        Annotation inDocument = local.get(key(name));
        if (inDocument != null) {
            return inDocument.copy();
        }
        return stored.computeIfAbsent(key(name), unused -> findKnown(name))
                .filter(row -> row.info() != null || findCategory(row.categoryId()) != null)
                .map(this::toAnnotation)
                .orElse(null);
    }

    /**
     * Keeps the annotation when a row object is replaced by an edited copy. The information is kept only
     * when the name did not change, the category always.
     */
    public void transfer(FrequencyDocument document, Object replaced, Object replacement) {
        Annotation annotation = document.getAnnotation(replaced);
        document.setAnnotation(replaced, null);
        if (annotation == null || annotation.isEmpty()) {
            inheritByName(document, List.of(replacement));
            return;
        }
        if (!sameName(nameOf(replaced), nameOf(replacement))) {
            annotation.setInfo(null);
            annotation.setInfoSource(null);
        }
        document.setAnnotation(replacement, annotation);
        persist(document);
    }

    /**
     * @return name of a row which can carry an annotation, {@code null} for anything else.
     */
    public static String nameOf(Object element) {
        if (element instanceof Group group) {
            return group.getName();
        }
        if (element instanceof Pathogen pathogen) {
            return pathogen.getName();
        }
        if (element instanceof Program program) {
            return program.getName();
        }
        return null;
    }

    private Annotation toAnnotation(AnnotationRow row) {
        // a category deleted meanwhile is simply not there any more
        Category category = findCategory(row.categoryId());
        Annotation annotation = new Annotation(category == null ? null : category.id(), row.info(), row.infoSource());
        annotation.setUpdatedAt(row.updatedAt());
        return annotation;
    }

    private static AnnotationRow toRow(String fileName, int lineNumber, String name, Annotation annotation,
                                       String now) {
        if (annotation.getUpdatedAt() == null) {
            annotation.setUpdatedAt(now);
        }
        return new AnnotationRow(fileName, lineNumber, name == null ? "" : name.strip(), annotation.getCategoryId(),
                annotation.getInfo(), annotation.getInfoSource(), annotation.getUpdatedAt());
    }

    private static boolean sameName(String first, String second) {
        return first != null && second != null && key(first).equals(key(second));
    }

    private static String key(String name) {
        return Formats.normalize(name).strip();
    }

    private void report(String message, Exception cause) {
        errorHandler.accept(message + ": " + (cause.getMessage() != null ? cause.getMessage()
                : cause.getClass().getSimpleName()));
    }

    /**
     * Closes the database; called once when the program ends.
     */
    public void close() {
        try {
            database.close();
        } catch (SQLException e) {
            report("Databázi se nepodařilo zavřít", e);
        }
    }
}
