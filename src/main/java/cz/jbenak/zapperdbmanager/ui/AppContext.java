package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.document.Workspace;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.service.AnnotationService;
import cz.jbenak.zapperdbmanager.service.CatalogService;
import cz.jbenak.zapperdbmanager.service.CategoryFilter;
import cz.jbenak.zapperdbmanager.service.Formats;
import cz.jbenak.zapperdbmanager.service.InfoProvider;
import cz.jbenak.zapperdbmanager.service.LookupService;
import cz.jbenak.zapperdbmanager.service.LookupSettings;
import cz.jbenak.zapperdbmanager.service.PreferredInfoProvider;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Services of the main window shared with the controllers of its parts.
 */
public final class AppContext {

    /** Shows a place of a document in its editor. */
    public interface Navigator {

        /**
         * @param groupIndex index of the group/program to select
         * @param itemIndex  index of the item to select, negative for none
         */
        void show(FrequencyDocument document, int groupIndex, int itemIndex);
    }

    /** Separates the title of a source of information from its address in the stored text. */
    private static final String SOURCE_SEPARATOR = "\n";

    private final Workspace workspace;
    private final Supplier<Window> window;
    private final Consumer<String> status;
    private final Navigator navigator;
    private final AnnotationService annotations;
    private final PreferredInfoProvider infoProvider;
    private final LookupSettings lookupSettings;
    private final ObjectProperty<CategoryFilter> categoryFilter =
            new SimpleObjectProperty<>(this, "categoryFilter", CategoryFilter.ALL);
    private Consumer<String> browser = address -> {
    };

    AppContext(Workspace workspace, Supplier<Window> window, Consumer<String> status, Navigator navigator,
               AnnotationService annotations, PreferredInfoProvider infoProvider) {
        this.workspace = workspace;
        this.window = window;
        this.status = status;
        this.navigator = navigator;
        this.annotations = annotations;
        this.infoProvider = infoProvider;
        this.lookupSettings = new LookupSettings(annotations);
        infoProvider.setModel(lookupSettings.createProvider());
    }

    public Workspace workspace() {
        return workspace;
    }

    public Window window() {
        return window.get();
    }

    /**
     * Shows a short message in the status bar.
     */
    public void status(String message) {
        status.accept(message);
    }

    public void navigate(FrequencyDocument document, int groupIndex, int itemIndex) {
        navigator.show(document, groupIndex, itemIndex);
    }

    /**
     * @return categories and looked-up information of the rows, kept in the program database.
     */
    public AnnotationService annotations() {
        return annotations;
    }

    /**
     * @return online source of brief information about names.
     */
    public InfoProvider infoProvider() {
        return infoProvider;
    }

    /**
     * @return category which lists and search results are restricted to.
     */
    public CategoryFilter getCategoryFilter() {
        return categoryFilter.get();
    }

    public void setCategoryFilter(CategoryFilter filter) {
        categoryFilter.set(filter == null ? CategoryFilter.ALL : filter);
    }

    public ObjectProperty<CategoryFilter> categoryFilterProperty() {
        return categoryFilter;
    }

    /**
     * Sets how addresses of sources are opened (the web browser of the system).
     */
    void setBrowser(Consumer<String> browser) {
        this.browser = browser;
    }

    // ----------------------------------------------------------------------------------- sources of information

    /**
     * @return text stored as the source of information: the title and, on the next line, the address.
     */
    static String source(String title, String address) {
        return address == null || address.isBlank() ? title : title + SOURCE_SEPARATOR + address;
    }

    static String sourceTitle(String source) {
        int separator = source == null ? -1 : source.indexOf(SOURCE_SEPARATOR);
        return separator < 0 ? source : source.substring(0, separator);
    }

    static String sourceAddress(String source) {
        int separator = source == null ? -1 : source.indexOf(SOURCE_SEPARATOR);
        return separator < 0 ? null : source.substring(separator + 1).strip();
    }

    /**
     * Opens the address of a stored source in the web browser; only web addresses are opened.
     */
    public void openSource(String source) {
        browse(sourceAddress(source));
    }

    // ------------------------------------------------------------------------------------------------ dialogs

    /**
     * Shows what is known about the name of the given row and lets the user look it up, edit and store it.
     *
     * @param element group, pathogen or program
     */
    public void showInfo(FrequencyDocument document, Object element) {
        if (AnnotationService.nameOf(element) == null) {
            return;
        }
        InfoDialogController dialog = Dialogs.open(window(), "info-dialog.fxml",
                (InfoDialogController controller) -> controller.configure(this, document, element));
        if (dialog.isConfirmed()) {
            status("Informace uloženy: " + AnnotationService.nameOf(element));
        }
    }

    /**
     * @return which service information is looked up with, including the stored keys and models.
     */
    public LookupSettings lookupSettings() {
        return lookupSettings;
    }

    /**
     * Stores the choice of the service looking information up and starts using it; a service without its
     * key leaves the lookups to Wikipedia.
     */
    public void applyLookup(LookupService service, String apiKey, String model) {
        lookupSettings.store(service, apiKey, model);
        infoProvider.setModel(lookupSettings.createProvider());
        status("Informace se dohledávají pomocí: " + lookupSettings.service().getLabel());
    }

    /**
     * Opens the given address in the web browser; only web addresses are opened.
     */
    public void browse(String address) {
        if (address != null && address.startsWith("https://")) {
            browser.accept(address);
        }
    }

    /**
     * Opens the settings of the source of information.
     */
    public void openLookupSettings(Window owner) {
        Dialogs.open(owner, "lookup-settings-dialog.fxml",
                (LookupSettingsDialogController controller) -> controller.configure(this));
    }

    /**
     * Opens the editor of the list of categories.
     */
    public void manageCategories() {
        manageCategories(window());
    }

    public void manageCategories(Window owner) {
        Dialogs.open(owner, "categories-dialog.fxml",
                (CategoriesDialogController controller) -> controller.configure(this));
    }

    /**
     * Asks for the name of a new catalog and creates it. The new catalog becomes the target catalog.
     *
     * @return created catalog or {@code null} when cancelled
     */
    public EtdflDocument promptNewCatalog(Window owner) {
        Optional<String> name = Dialogs.promptName(owner, "Nový katalog",
                "Katalog je vlastní soubor se skupinami patogenů. Uloží se, až zvolíte Uložit.",
                "Název katalogu", "Katalog", "Vytvořit", Validators::fileName);
        if (name.isEmpty()) {
            return null;
        }
        String fileName = name.get().contains(".") ? name.get() : name.get() + ".txt";
        EtdflDocument catalog = workspace.createCatalog(fileName);
        status("Vytvořen nový katalog „" + catalog.getName() + "“.");
        return catalog;
    }

    /**
     * Lets the user choose a catalog and takes the given blocks over into it. The rows taken over keep the
     * category and the information known about their names.
     *
     * @param blocks groups with the pathogens to take over (already converted to the catalog format)
     */
    public void addToCatalog(List<Group> blocks) {
        if (blocks.isEmpty()) {
            return;
        }
        AddToCatalogDialogController dialog = Dialogs.open(window(), "add-to-catalog-dialog.fxml",
                (AddToCatalogDialogController controller) -> controller.configure(this, blocks));
        if (!dialog.isConfirmed()) {
            return;
        }
        EtdflDocument catalog = dialog.getCatalog();
        Map<Object, Boolean> before = new IdentityHashMap<>();
        catalog.forEachNamedElement((element, name, lineNumber, group) -> before.put(element, Boolean.TRUE));
        CatalogService.AddResult result = CatalogService.add(catalog, blocks, dialog.getTargetGroupName());
        List<Object> added = new ArrayList<>();
        catalog.forEachNamedElement((element, name, lineNumber, group) -> {
            if (!before.containsKey(element)) {
                added.add(element);
            }
        });
        annotations.inheritByName(catalog, added);
        workspace.setTargetCatalog(catalog);
        String message = "Do katalogu „" + catalog.getName() + "“ převzato "
                + Formats.plural(result.itemsAdded(), "položka", "položky", "položek");
        if (result.groupsCreated() > 0) {
            message += " (" + Formats.plural(result.groupsCreated(), "nová skupina", "nové skupiny", "nových skupin")
                    + ")";
        }
        status(message + ".");
    }
}
