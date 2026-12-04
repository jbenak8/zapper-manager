package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.ZapperDbManagerApp;
import cz.jbenak.zapperdbmanager.document.CaflDocument;
import cz.jbenak.zapperdbmanager.document.DocumentReader;
import cz.jbenak.zapperdbmanager.document.DocumentWriter;
import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.document.FileFormat;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.document.Workspace;
import cz.jbenak.zapperdbmanager.service.AnnotationService;
import cz.jbenak.zapperdbmanager.service.CategoryFilter;
import cz.jbenak.zapperdbmanager.service.DocumentLoader;
import cz.jbenak.zapperdbmanager.service.Formats;
import cz.jbenak.zapperdbmanager.service.PreferredInfoProvider;
import cz.jbenak.zapperdbmanager.service.SearchService;
import cz.jbenak.zapperdbmanager.service.WikipediaInfoProvider;
import cz.jbenak.zapperdbmanager.store.AppDatabase;
import cz.jbenak.zapperdbmanager.store.Category;
import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXTextField;
import javafx.animation.PauseTransition;
import javafx.collections.ListChangeListener;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.kordamp.ikonli.javafx.FontIcon;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

/**
 * Controller of {@code main-view.fxml}: the list of loaded files, the search field and the file operations.
 * The content area shows one of the nested views (editor of the selected file or the search results).
 */
public class MainController {

    private static final String PREF_LAST_FOLDER = "lastFolder";
    /** Identifiers of the buttons of the "unsaved changes" questions. */
    private static final String CHOICE_CANCEL = "cancel";
    private static final String CHOICE_DISCARD = "discard";
    private static final String CHOICE_SAVE = "save";
    private static final String STYLE_OUTLINE = "btn-outline";
    private static final String STYLE_PRIMARY = "btn-primary";
    /** Beginning of the messages about a file. */
    private static final String FILE = "Soubor ";

    @FXML
    private BorderPane root;
    @FXML
    private MFXTextField searchField;
    @FXML
    private FontIcon clearSearchIcon;
    @FXML
    private MFXButton resultsButton;
    @FXML
    private ComboBox<CategoryFilter> categoryFilterCombo;
    @FXML
    private MFXButton saveButton;
    @FXML
    private MFXButton saveAsButton;
    @FXML
    private MFXButton saveAllButton;
    @FXML
    private ListView<FrequencyDocument> fileList;
    @FXML
    private Label fileCountLabel;
    @FXML
    private Label targetCatalogLabel;
    @FXML
    private Label statusLabel;
    @FXML
    private Label summaryLabel;
    @FXML
    private VBox welcomePane;
    @FXML
    private VBox loadingOverlay;
    @FXML
    private Parent etdflEditor;
    @FXML
    private EtdflEditorController etdflEditorController;
    @FXML
    private Parent caflEditor;
    @FXML
    private CaflEditorController caflEditorController;
    @FXML
    private Parent searchView;
    @FXML
    private SearchController searchViewController;

    private final Workspace workspace = new Workspace();
    /** Categories and looked-up information, stored in the program database outside of the opened files. */
    private final AnnotationService annotations = AnnotationService.open(AppDatabase.defaultFile());
    private final Preferences preferences = Preferences.userNodeForPackage(MainController.class);
    private final PauseTransition searchDelay = new PauseTransition(Duration.millis(220));
    private AppContext context;
    private Stage stage;
    private FrequencyDocument currentDocument;
    /** True when the content area shows the search results instead of the editor of the selected file. */
    private boolean showingSearch;
    /** True when documents changed since the last search, so the results have to be refreshed before showing. */
    private boolean searchStale;
    private int runningLoads;

    // -------------------------------------------------------------------------------------------- initialising

    @FXML
    private void initialize() {
        annotations.setErrorHandler(this::setStatus);
        context = new AppContext(workspace, () -> stage, this::setStatus, this::navigateTo, annotations,
                new PreferredInfoProvider(new WikipediaInfoProvider()));
        etdflEditorController.init(context);
        caflEditorController.init(context);
        searchViewController.init(context);

        fileList.setItems(workspace.getDocuments());
        fileList.setCellFactory(list -> new FileCell());
        fileList.setPlaceholder(new Label("Zatím není načten žádný soubor"));
        fileList.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) ->
                onFileSelected(newValue));
        // a click on the already selected file returns from the search results to its editor
        fileList.setOnMouseClicked(event -> {
            if (showingSearch && fileList.getSelectionModel().getSelectedIndex() >= 0) {
                showingSearch = false;
                updateView();
            }
        });

        workspace.getDocuments().addListener(this::onWorkspaceChanged);
        workspace.targetCatalogProperty().addListener((observable, oldValue, newValue) -> {
            updateTargetCatalog();
            fileList.refresh();
        });

        searchField.textProperty().addListener((observable, oldValue, newValue) -> onSearchTextChanged());
        searchField.addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                onShowResults();
            } else if (event.getCode() == KeyCode.ESCAPE) {
                onClearSearch();
            }
        });
        searchDelay.setOnFinished(event -> {
            runSearch();
            showingSearch = true;
            updateView();
        });

        root.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });
        root.setOnDragDropped(event -> {
            boolean accepted = event.getDragboard().hasFiles();
            if (accepted) {
                List<Path> paths = new ArrayList<>();
                for (File file : event.getDragboard().getFiles()) {
                    paths.add(file.toPath());
                }
                load(paths);
            }
            event.setDropCompleted(accepted);
            event.consume();
        });

        categoryFilterCombo.setCellFactory(list -> new FilterCell());
        categoryFilterCombo.setButtonCell(new FilterCell());
        categoryFilterCombo.valueProperty().addListener((observable, oldValue, newValue) -> onCategoryFilterChosen());
        annotations.getCategories().addListener((ListChangeListener<Category>) change -> rebuildCategoryFilter());
        rebuildCategoryFilter();

        updateTargetCatalog();
        updateSummary();
        updateView();
    }

    /**
     * Fills the choice of the category filter: everything, each category and rows without a category.
     * The current choice is kept when its category still exists.
     */
    private void rebuildCategoryFilter() {
        CategoryFilter current = context.getCategoryFilter();
        List<CategoryFilter> choices = new ArrayList<>();
        choices.add(CategoryFilter.ALL);
        for (Category category : annotations.getCategories()) {
            choices.add(CategoryFilter.of(category.id()));
        }
        choices.add(CategoryFilter.UNCATEGORIZED);
        categoryFilterCombo.getItems().setAll(choices);
        categoryFilterCombo.setValue(choices.contains(current) ? current : CategoryFilter.ALL);
        fileList.refresh();
    }

    /**
     * The chosen category restricts the lists of the editors and the search. Choosing one shows everything
     * of that category across all loaded files.
     */
    private void onCategoryFilterChosen() {
        CategoryFilter chosen = categoryFilterCombo.getValue() == null ? CategoryFilter.ALL : categoryFilterCombo.getValue();
        if (chosen.equals(context.getCategoryFilter())) {
            return;
        }
        context.setCategoryFilter(chosen);
        searchDelay.stop();
        if (hasSearch()) {
            runSearch();
            showingSearch = true;
        } else {
            showingSearch = false;
        }
        updateView();
    }

    /**
     * @return true when there is something to search for: a text or a category.
     */
    private boolean hasSearch() {
        return !searchField.getText().isBlank() || !context.getCategoryFilter().isAll();
    }

    @FXML
    private void onLookupSettings() {
        context.openLookupSettings(stage);
    }

    @FXML
    private void onManageCategories() {
        context.manageCategories();
    }

    /**
     * Row of the category filter.
     */
    private final class FilterCell extends ListCell<CategoryFilter> {

        @Override
        protected void updateItem(CategoryFilter filter, boolean empty) {
            super.updateItem(filter, empty);
            if (empty || filter == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            Category category = annotations.findCategory(filter.categoryId());
            switch (filter.kind()) {
                case ALL -> {
                    setText("Všechny kategorie");
                    setGraphic(null);
                }
                case UNCATEGORIZED -> {
                    setText(CategoryViews.NONE);
                    setGraphic(CategoryViews.dot(null));
                }
                case CATEGORY -> {
                    setText(category == null ? "" : category.name());
                    setGraphic(CategoryViews.dot(category));
                }
            }
        }
    }

    /**
     * Connects the controller with its window. Files and folders given as program arguments are opened;
     * without arguments the folder used last time is loaded again.
     *
     * @param browser opens a web address in the browser of the system
     */
    public void attach(Stage stage, List<String> arguments, Consumer<String> browser) {
        this.stage = stage;
        context.setBrowser(browser);
        stage.setOnHidden(event -> annotations.close());
        if (!annotations.isPersistent()) {
            setStatus("Databázi programu se nepodařilo otevřít – kategorie a informace se tentokrát neuloží.");
        }
        stage.setOnCloseRequest(event -> {
            if (!confirmDiscardingChanges()) {
                event.consume();
            }
        });
        Scene scene = stage.getScene();
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F, KeyCombination.SHORTCUT_DOWN), () -> {
            searchField.requestFocus();
            searchField.selectAll();
        });
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN), this::onSave);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN,
                KeyCombination.SHIFT_DOWN), this::onSaveAll);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.O, KeyCombination.SHORTCUT_DOWN),
                this::onOpenFolder);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.N, KeyCombination.SHORTCUT_DOWN),
                this::onNewCatalog);
        updateView();

        List<Path> paths = new ArrayList<>();
        if (arguments.isEmpty()) {
            Path lastFolder = lastFolder();
            if (lastFolder != null) {
                paths.add(lastFolder);
            }
        } else {
            for (String argument : arguments) {
                try {
                    paths.add(Path.of(argument));
                } catch (InvalidPathException e) {
                    setStatus("Neplatná cesta: " + argument);
                }
            }
        }
        if (!paths.isEmpty()) {
            load(paths);
        }
    }

    private Path lastFolder() {
        String stored = preferences.get(PREF_LAST_FOLDER, null);
        if (stored == null) {
            return null;
        }
        try {
            Path folder = Path.of(stored);
            return Files.isDirectory(folder) ? folder : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    // ----------------------------------------------------------------------------------------------- the views

    private void onFileSelected(FrequencyDocument document) {
        if (document == currentDocument) {
            return;
        }
        currentDocument = document;
        showingSearch = false;
        etdflEditorController.setDocument(document instanceof EtdflDocument etdfl ? etdfl : null);
        caflEditorController.setDocument(document instanceof CaflDocument cafl ? cafl : null);
        updateView();
    }

    private void updateView() {
        show(searchView, showingSearch);
        show(etdflEditor, !showingSearch && currentDocument instanceof EtdflDocument);
        show(caflEditor, !showingSearch && currentDocument instanceof CaflDocument);
        show(welcomePane, !showingSearch && currentDocument == null);
        boolean hasQuery = hasSearch();
        show(resultsButton, hasQuery && !showingSearch);
        clearSearchIcon.setVisible(!searchField.getText().isEmpty());
        updateActions();
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private void updateActions() {
        saveButton.setDisable(currentDocument == null || !currentDocument.isDirty());
        saveAsButton.setDisable(currentDocument == null);
        saveAllButton.setDisable(!workspace.hasUnsavedChanges());
        if (stage != null) {
            String title = ZapperDbManagerApp.TITLE;
            if (currentDocument != null) {
                title += " – " + currentDocument.getName() + (currentDocument.isDirty() ? " •" : "");
            }
            stage.setTitle(title);
        }
    }

    private void onWorkspaceChanged(ListChangeListener.Change<? extends FrequencyDocument> change) {
        boolean removed = false;
        while (change.next()) {
            if (change.wasRemoved()) {
                removed = true;
            }
        }
        updateSummary();
        updateActions();
        if (hasSearch()) {
            if (removed && showingSearch) {
                // results may point to a file which is not opened any more
                runSearch();
            } else {
                searchStale = true;
            }
        }
    }

    private void updateSummary() {
        int groups = 0;
        int items = 0;
        for (FrequencyDocument document : workspace.getDocuments()) {
            groups += document.getGroupCount();
            items += document.getItemCount();
        }
        int files = workspace.getDocuments().size();
        fileCountLabel.setText(Formats.count(files));
        summaryLabel.setText(files == 0 ? "" : Formats.plural(files, "soubor", "soubory", "souborů") + Formats.SEPARATOR
                + Formats.plural(groups, "skupina", "skupiny", "skupin") + Formats.SEPARATOR
                + Formats.plural(items, "položka", "položky", "položek"));
    }

    private void updateTargetCatalog() {
        EtdflDocument catalog = workspace.getTargetCatalog();
        targetCatalogLabel.setText(catalog != null ? catalog.getName() : "Zatím není zvolen");
    }

    private void setStatus(String message) {
        statusLabel.setText(message);
    }

    private void selectDocument(FrequencyDocument document) {
        int index = workspace.indexOf(document);
        if (index >= 0) {
            fileList.getSelectionModel().clearAndSelect(index);
            fileList.scrollTo(Math.max(0, index - 2));
        }
    }

    /**
     * Shows the given place of a document in its editor (used by the search results).
     */
    private void navigateTo(FrequencyDocument document, int groupIndex, int itemIndex) {
        if (workspace.indexOf(document) < 0) {
            setStatus(FILE + document.getName() + " už není otevřen.");
            return;
        }
        selectDocument(document);
        showingSearch = false;
        updateView();
        if (document instanceof EtdflDocument) {
            etdflEditorController.reveal(groupIndex, itemIndex);
        } else {
            caflEditorController.reveal(groupIndex, itemIndex);
        }
    }

    // -------------------------------------------------------------------------------------------------- search

    private void onSearchTextChanged() {
        if (!hasSearch()) {
            searchDelay.stop();
            showingSearch = false;
            updateView();
        } else {
            searchDelay.playFromStart();
            clearSearchIcon.setVisible(true);
        }
    }

    private void runSearch() {
        searchStale = false;
        CategoryFilter filter = context.getCategoryFilter();
        searchViewController.show(SearchService.search(workspace.getDocuments(), searchField.getText(), filter),
                restrictionName(filter));
    }

    /**
     * @return name of the category the search is restricted to, {@code null} when it is not restricted
     */
    private String restrictionName(CategoryFilter filter) {
        if (filter.isAll()) {
            return null;
        }
        Category category = annotations.findCategory(filter.categoryId());
        return category == null ? CategoryViews.NONE : category.name();
    }

    @FXML
    private void onShowResults() {
        if (!hasSearch()) {
            return;
        }
        searchDelay.stop();
        if (searchStale || !showingSearch) {
            runSearch();
        }
        showingSearch = true;
        updateView();
    }

    @FXML
    private void onClearSearch() {
        searchField.clear();
    }

    // ------------------------------------------------------------------------------------------------- loading

    @FXML
    private void onOpenFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Otevřít složku se soubory frekvencí");
        Path lastFolder = lastFolder();
        if (lastFolder != null) {
            chooser.setInitialDirectory(lastFolder.toFile());
        }
        File folder = chooser.showDialog(stage);
        if (folder != null) {
            preferences.put(PREF_LAST_FOLDER, folder.getAbsolutePath());
            load(List.of(folder.toPath()));
        }
    }

    @FXML
    private void onOpenFiles() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Otevřít soubory frekvencí");
        Path lastFolder = lastFolder();
        if (lastFolder != null) {
            chooser.setInitialDirectory(lastFolder.toFile());
        }
        List<File> files = chooser.showOpenMultipleDialog(stage);
        if (files != null && !files.isEmpty()) {
            List<Path> paths = new ArrayList<>();
            for (File file : files) {
                paths.add(file.toPath());
            }
            load(paths);
        }
    }

    /**
     * Reads the given files and folders in the background and adds the recognised documents to the list.
     */
    private void load(List<Path> paths) {
        Task<DocumentLoader.LoadResult> task = new Task<>() {
            @Override
            protected DocumentLoader.LoadResult call() {
                return DocumentLoader.load(paths);
            }
        };
        task.setOnSucceeded(event -> {
            loadFinished();
            onLoaded(task.getValue());
        });
        task.setOnFailed(event -> {
            loadFinished();
            Throwable error = task.getException();
            Dialogs.inform(stage, Dialogs.Kind.DANGER, "Načtení se nezdařilo",
                    error != null ? String.valueOf(error.getMessage()) : "Neznámá chyba.");
        });
        runningLoads++;
        show(loadingOverlay, true);
        Thread thread = new Thread(task, "document-loader");
        thread.setDaemon(true);
        thread.start();
    }

    private void loadFinished() {
        runningLoads--;
        show(loadingOverlay, runningLoads > 0);
    }

    private void onLoaded(DocumentLoader.LoadResult result) {
        int alreadyOpen = 0;
        List<FrequencyDocument> added = new ArrayList<>();
        for (FrequencyDocument document : result.documents()) {
            if (workspace.findByPath(document.getPath()).isPresent()) {
                alreadyOpen++;
            } else {
                added.add(document);
            }
        }
        for (FrequencyDocument document : added) {
            annotations.attach(document);
        }
        workspace.getDocuments().addAll(added);
        if (!added.isEmpty() && (currentDocument == null || added.size() == 1)) {
            selectDocument(added.getFirst());
        }

        StringBuilder message = new StringBuilder("Načteno: ")
                .append(Formats.plural(added.size(), "soubor", "soubory", "souborů"));
        if (alreadyOpen > 0) {
            message.append("  •  již otevřeno: ").append(alreadyOpen);
        }
        if (result.skipped() > 0) {
            message.append("  •  přeskočeno (jiný formát): ").append(result.skipped());
        }
        setStatus(message.toString());

        if (!result.errors().isEmpty()) {
            List<String> details = new ArrayList<>();
            for (Map.Entry<Path, String> error : result.errors().entrySet()) {
                details.add(error.getKey().getFileName() + ": " + error.getValue());
            }
            Dialogs.showDetails(stage, Dialogs.Kind.WARNING, "Některé soubory se nepodařilo načíst",
                    "Tyto soubory nebyly otevřeny:", details);
        }
    }

    @FXML
    private void onNewCatalog() {
        EtdflDocument catalog = context.promptNewCatalog(stage);
        if (catalog != null) {
            selectDocument(catalog);
        }
    }

    // -------------------------------------------------------------------------------------------------- saving

    @FXML
    private void onSave() {
        if (currentDocument != null && currentDocument.isDirty()) {
            save(currentDocument, false);
        }
    }

    @FXML
    private void onSaveAs() {
        if (currentDocument != null) {
            save(currentDocument, true);
        }
    }

    @FXML
    private void onSaveAll() {
        saveAll();
    }

    /**
     * @return false when some document could not be saved or the user cancelled choosing its file.
     */
    private boolean saveAll() {
        for (FrequencyDocument document : new ArrayList<>(workspace.getDocuments())) {
            if (document.isDirty() && !save(document, false)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Writes the document to its file; asks for the file when the document is new or {@code chooseTarget} is set.
     *
     * @return true when the document was written
     */
    private boolean save(FrequencyDocument document, boolean chooseTarget) {
        Path target = document.getPath();
        if (target == null || chooseTarget) {
            target = chooseSaveTarget(document);
            if (target == null) {
                return false;
            }
            Optional<FrequencyDocument> opened = workspace.findByPath(target);
            if (opened.isPresent() && opened.get() != document) {
                Dialogs.inform(stage, Dialogs.Kind.WARNING, "Soubor je právě otevřen",
                        FILE + target.getFileName() + " je načten v seznamu jako jiný dokument. "
                                + "Zvolte jiný název, nebo jej nejprve zavřete.");
                return false;
            }
        }
        try {
            DocumentWriter.write(document, target);
        } catch (IOException | RuntimeException e) {
            Dialogs.inform(stage, Dialogs.Kind.DANGER, "Soubor se nepodařilo uložit",
                    target + "\n" + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
            return false;
        }
        document.getWarnings().clear();
        document.markSaved(target);
        // the references to the rows are stored anew: lines and the name of the file may have changed
        annotations.persist(document);
        setStatus("Uloženo: " + target);
        return true;
    }

    private Path chooseSaveTarget(FrequencyDocument document) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Uložit " + document.getName());
        Path folder = document.getPath() != null ? document.getPath().toAbsolutePath().getParent() : lastFolder();
        if (folder != null && Files.isDirectory(folder)) {
            chooser.setInitialDirectory(folder.toFile());
        }
        chooser.setInitialFileName(document.getName());
        FileChooser.ExtensionFilter text = new FileChooser.ExtensionFilter("Textové soubory (*.txt)", "*.txt");
        FileChooser.ExtensionFilter csv = new FileChooser.ExtensionFilter("Soubory CSV (*.csv)", "*.csv");
        FileChooser.ExtensionFilter all = new FileChooser.ExtensionFilter("Všechny soubory", "*.*");
        if (document.getFormat() == FileFormat.CAFL) {
            chooser.getExtensionFilters().addAll(all, text, csv);
        } else if (document.getName().toLowerCase().endsWith(".txt")) {
            chooser.getExtensionFilters().addAll(text, all);
        } else {
            chooser.getExtensionFilters().addAll(all, text);
        }
        File file = chooser.showSaveDialog(stage);
        return file != null ? file.toPath() : null;
    }

    // ------------------------------------------------------------------------------ closing the application

    /**
     * Asks what to do with unsaved changes before the application is closed.
     *
     * @return true when the application may be closed
     */
    private boolean confirmDiscardingChanges() {
        if (!workspace.hasUnsavedChanges()) {
            return true;
        }
        List<String> names = new ArrayList<>();
        for (FrequencyDocument document : workspace.getDocuments()) {
            if (document.isDirty()) {
                names.add(document.getName());
            }
        }
        String choice = Dialogs.choose(stage, Dialogs.Kind.WARNING, "Uložit změny před ukončením?",
                "Tyto soubory obsahují neuložené změny:", names, List.of(
                        new Dialogs.Choice(CHOICE_CANCEL, "Zrušit", STYLE_OUTLINE),
                        new Dialogs.Choice(CHOICE_DISCARD, "Ukončit bez uložení", STYLE_OUTLINE),
                        new Dialogs.Choice(CHOICE_SAVE, "Uložit vše a ukončit", STYLE_PRIMARY)));
        if (CHOICE_SAVE.equals(choice)) {
            return saveAll();
        }
        return CHOICE_DISCARD.equals(choice);
    }

    // ----------------------------------------------------------------------------------------- file list cells

    /**
     * Row of the file list: icon by format, name, summary and marks (target catalog, warnings, unsaved changes).
     */
    private final class FileCell extends ListCell<FrequencyDocument> {

        private final StackPane avatar = new StackPane();
        private final FontIcon icon = new FontIcon();
        private final Label name = new Label();
        private final Label subtitle = new Label();
        private final FontIcon targetMark = new FontIcon("mdi2b-bookmark");
        private final FontIcon warningMark = new FontIcon("mdi2a-alert-outline");
        private final Region dirtyMark = new Region();
        private final HBox box;
        private final Tooltip tooltip = new Tooltip();
        private final MenuItem saveItem = new MenuItem("Uložit");
        private final MenuItem saveAsItem = new MenuItem("Uložit jako…");
        private final MenuItem reloadItem = new MenuItem("Znovu načíst z disku");
        private final MenuItem targetItem = new MenuItem("Nastavit jako cílový katalog");
        private final MenuItem closeItem = new MenuItem("Zavřít soubor");
        private final ContextMenu menu = new ContextMenu(saveItem, saveAsItem, reloadItem, new SeparatorMenuItem(),
                targetItem, new SeparatorMenuItem(), closeItem);

        FileCell() {
            icon.setIconSize(19);
            avatar.getChildren().add(icon);
            avatar.getStyleClass().add("file-avatar");
            name.getStyleClass().add("file-name");
            name.setTextOverrun(OverrunStyle.ELLIPSIS);
            subtitle.getStyleClass().add("file-subtitle");
            subtitle.setTextOverrun(OverrunStyle.ELLIPSIS);
            VBox texts = new VBox(1, name, subtitle);
            texts.setMinWidth(0);
            HBox.setHgrow(texts, Priority.ALWAYS);
            targetMark.setIconSize(16);
            targetMark.getStyleClass().add("target-icon");
            warningMark.setIconSize(16);
            warningMark.getStyleClass().add("warning-icon");
            dirtyMark.getStyleClass().add("dirty-dot");
            box = new HBox(avatar, texts, targetMark, warningMark, dirtyMark);
            box.getStyleClass().add("file-cell");
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            setPrefWidth(0);

            saveItem.setOnAction(event -> save(getItem(), false));
            saveAsItem.setOnAction(event -> save(getItem(), true));
            reloadItem.setOnAction(event -> reloadDocument(getItem()));
            targetItem.setOnAction(event -> {
                workspace.setTargetCatalog((EtdflDocument) getItem());
                setStatus("Cílový katalog: " + getItem().getName());
            });
            closeItem.setOnAction(event -> closeDocument(getItem()));
            menu.setOnShowing(event -> {
                FrequencyDocument document = getItem();
                saveItem.setDisable(document == null || !document.isDirty());
                reloadItem.setDisable(document == null || document.getPath() == null);
                targetItem.setDisable(!(document instanceof EtdflDocument)
                        || workspace.getTargetCatalog() == document);
            });
        }

        private void closeDocument(FrequencyDocument document) {
            if (document.isDirty()) {
                String choice = Dialogs.choose(stage, Dialogs.Kind.WARNING, "Uložit změny?",
                        FILE + document.getName() + " obsahuje neuložené změny.", null, List.of(
                                new Dialogs.Choice(CHOICE_CANCEL, "Zrušit", STYLE_OUTLINE),
                                new Dialogs.Choice(CHOICE_DISCARD, "Zavřít bez uložení", STYLE_OUTLINE),
                                new Dialogs.Choice(CHOICE_SAVE, "Uložit a zavřít", STYLE_PRIMARY)));
                boolean keepOpen = choice == null || CHOICE_CANCEL.equals(choice)
                        || (CHOICE_SAVE.equals(choice) && !save(document, false));
                if (keepOpen) {
                    return;
                }
            }
            workspace.close(document);
            setStatus("Zavřeno: " + document.getName());
        }

        private void reloadDocument(FrequencyDocument document) {
            if (document.getPath() == null) {
                return;
            }
            if (document.isDirty() && !Dialogs.confirm(stage, Dialogs.Kind.WARNING, "Zahodit změny?",
                    FILE + document.getName() + " se znovu načte z disku a neuložené změny budou ztraceny.",
                    "Znovu načíst")) {
                return;
            }
            FrequencyDocument fresh;
            try {
                fresh = DocumentReader.read(document.getPath());
            } catch (IOException | RuntimeException e) {
                Dialogs.inform(stage, Dialogs.Kind.DANGER, "Soubor se nepodařilo načíst",
                        document.getPath() + "\n" + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
                return;
            }
            annotations.attach(fresh);
            boolean wasTarget = workspace.getTargetCatalog() == document;
            int index = workspace.indexOf(document);
            workspace.getDocuments().set(index, fresh);
            if (wasTarget) {
                workspace.setTargetCatalog(fresh instanceof EtdflDocument etdfl ? etdfl : null);
            }
            selectDocument(fresh);
            setStatus("Znovu načteno: " + fresh.getName());
        }

        @Override
        protected void updateItem(FrequencyDocument document, boolean empty) {
            super.updateItem(document, empty);
            if (empty || document == null) {
                setGraphic(null);
                setContextMenu(null);
                setTooltip(null);
                return;
            }
            boolean etdfl = document instanceof EtdflDocument;
            icon.setIconLiteral(etdfl ? "mdi2v-virus-outline" : "mdi2s-sine-wave");
            avatar.getStyleClass().removeAll("avatar-etdfl", "avatar-cafl");
            avatar.getStyleClass().add(etdfl ? "avatar-etdfl" : "avatar-cafl");
            name.setText(document.getName());
            subtitle.setText(etdfl
                    ? Formats.plural(document.getGroupCount(), "skupina", "skupiny", "skupin") + Formats.SEPARATOR
                    + Formats.plural(document.getItemCount(), "položka", "položky", "položek")
                    : Formats.plural(document.getGroupCount(), "program", "programy", "programů") + Formats.SEPARATOR
                    + Formats.plural(document.getItemCount(), "podprogram", "podprogramy", "podprogramů"));
            show(targetMark, workspace.getTargetCatalog() == document);
            show(warningMark, !document.getWarnings().isEmpty());
            show(dirtyMark, document.isDirty());
            tooltip.setText((document.getPath() != null ? document.getPath().toAbsolutePath().toString()
                    : "Nový soubor – zatím není uložen") + "\n" + document.getFormat().getLabel()
                    + (document.isDirty() ? "\nObsahuje neuložené změny" : "")
                    + (document.getWarnings().isEmpty() ? "" : "\nUpozornění při načtení: "
                    + document.getWarnings().size()));
            setTooltip(tooltip);
            setContextMenu(menu);
            setGraphic(box);
        }
    }
}
