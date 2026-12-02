package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.document.Workspace;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.service.CatalogService;
import cz.jbenak.zapperdbmanager.service.Formats;
import javafx.stage.Window;

import java.util.List;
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

    private final Workspace workspace;
    private final Supplier<Window> window;
    private final Consumer<String> status;
    private final Navigator navigator;

    AppContext(Workspace workspace, Supplier<Window> window, Consumer<String> status, Navigator navigator) {
        this.workspace = workspace;
        this.window = window;
        this.status = status;
        this.navigator = navigator;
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
     * Lets the user choose a catalog and takes the given blocks over into it.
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
        CatalogService.AddResult result = CatalogService.add(catalog, blocks, dialog.getTargetGroupName());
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
