package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.Annotation;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.service.AnnotationService;
import cz.jbenak.zapperdbmanager.service.CategoryGuesser;
import cz.jbenak.zapperdbmanager.service.InfoProvider.InfoResult;
import cz.jbenak.zapperdbmanager.store.AnnotationRow;
import cz.jbenak.zapperdbmanager.store.Category;
import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXProgressSpinner;
import io.github.palexdev.materialfx.controls.MFXTextField;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextArea;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Controller of {@code info-dialog.fxml}: brief information about the name of a row. The information is
 * looked up online (the name is the search key), can be edited and is stored together with the category.
 */
public class InfoDialogController extends DialogController {

    /** Stands for "no category" in the list of categories. */
    private static final Category NO_CATEGORY = new Category(-1, CategoryViews.NONE, null, -1);

    @FXML
    private Label nameLabel;
    @FXML
    private MFXTextField termField;
    @FXML
    private MFXButton lookupButton;
    @FXML
    private Label providerHintLabel;
    @FXML
    private MFXProgressSpinner spinner;
    @FXML
    private Label statusLabel;
    @FXML
    private TextArea infoArea;
    @FXML
    private Hyperlink sourceLink;
    @FXML
    private ComboBox<Category> categoryCombo;
    @FXML
    private Label categoryHintLabel;

    private AppContext context;
    private FrequencyDocument document;
    private Object element;
    private String name;
    /** Source of the text in the form, see {@link AppContext#source}. */
    private String source;
    /** Number of the last started lookup; answers of older ones are ignored. */
    private int lookups;

    @FXML
    private void initialize() {
        categoryCombo.setCellFactory(list -> new CategoryListCell());
        categoryCombo.setButtonCell(new CategoryListCell());
        setBusy(false);
        showSource(null);
        categoryHintLabel.setText("");
    }

    /**
     * @param element group, pathogen or program whose name is looked up
     */
    void configure(AppContext context, FrequencyDocument document, Object element) {
        this.context = context;
        this.document = document;
        this.element = element;
        this.name = AnnotationService.nameOf(element);
        nameLabel.setText(name);
        termField.setText(name == null ? "" : name.strip());
        providerHintLabel.setText(context.infoProvider().describe());

        List<Category> choices = new ArrayList<>(context.annotations().getCategories());
        choices.add(NO_CATEGORY);
        categoryCombo.getItems().setAll(choices);
        select(context.annotations().categoryOf(document, element));

        Annotation annotation = document.getAnnotation(element);
        if (annotation != null && annotation.hasInfo()) {
            infoArea.setText(annotation.getInfo());
            showSource(annotation.getInfoSource());
            setStatus("Uložené informace. Tlačítkem Dohledat je načtete znovu.");
            return;
        }
        Optional<AnnotationRow> known = context.annotations().findKnown(name).filter(row -> row.info() != null);
        if (known.isPresent()) {
            infoArea.setText(known.get().info());
            showSource(known.get().infoSource());
            setStatus("Použity informace uložené dříve u stejného názvu (soubor "
                    + known.get().fileName() + "). Uložením je přiřadíte i tomuto řádku.");
            suggest(context.annotations().findCategory(known.get().categoryId()), "podle dříve uloženého řádku");
            return;
        }
        startLookup();
    }

    private void select(Category category) {
        int index = category == null ? -1 : categoryCombo.getItems().indexOf(category);
        categoryCombo.getSelectionModel().select(index >= 0 ? index : categoryCombo.getItems().size() - 1);
    }

    /**
     * Preselects a category when the row has none yet.
     */
    private void suggest(Category category, String reason) {
        if (category != null && categoryCombo.getValue() == NO_CATEGORY) {
            select(category);
            categoryHintLabel.setText("Navrženo " + reason + ".");
        }
    }

    private void suggestFromText(String text) {
        CategoryGuesser.guess(name, text)
                .map(kind -> context.annotations().findCategoryByName(kind.getCategoryName()))
                .ifPresent(category -> suggest(category, "podle názvu a textu"));
    }

    private void showSource(String newSource) {
        source = newSource;
        boolean visible = newSource != null;
        sourceLink.setText(visible ? "Zdroj: " + AppContext.sourceTitle(newSource) : "");
        sourceLink.setVisible(visible);
        sourceLink.setManaged(visible);
        sourceLink.setVisited(false);
    }

    private void setBusy(boolean busy) {
        spinner.setVisible(busy);
        spinner.setManaged(busy);
        lookupButton.setDisable(busy);
    }

    @FXML
    private void onLookup() {
        startLookup();
    }

    /**
     * Looks the term up in the background; the dialog stays usable meanwhile.
     */
    private void startLookup() {
        String term = termField.getText() == null ? "" : termField.getText().strip();
        if (term.isEmpty()) {
            setStatus("Zadejte hledaný výraz.");
            return;
        }
        int ticket = ++lookups;
        setBusy(true);
        setStatus("Hledám „" + term + "“…");
        List<String> categories = context.annotations().getCategories().stream().map(Category::name).toList();
        Task<Optional<InfoResult>> task = new Task<>() {
            @Override
            protected Optional<InfoResult> call() throws Exception {
                return context.infoProvider().lookup(term, categories);
            }
        };
        task.setOnSucceeded(event -> {
            if (ticket == lookups) {
                setBusy(false);
                task.getValue().ifPresentOrElse(this::showFound, () -> showNothingFound(term));
            }
        });
        task.setOnFailed(event -> {
            if (ticket == lookups) {
                setBusy(false);
                Throwable error = task.getException();
                setStatus("Vyhledání se nezdařilo (" + (error == null || error.getMessage() == null
                        ? "neznámá chyba" : error.getMessage()) + "). Zkontrolujte připojení k internetu.");
            }
        });
        Thread thread = new Thread(task, "info-lookup");
        thread.setDaemon(true);
        thread.start();
    }

    private void showNothingFound(String term) {
        setStatus("Pro výraz „" + term + "“ se nic nenašlo. Zkuste jej upřesnit (rozepsat zkratku, "
                + "použít odborný název), nebo text napište sami.");
        suggestFromText(null);
    }

    private void showFound(InfoResult found) {
        infoArea.setText(found.summary());
        showSource(AppContext.source(found.sourceTitle(), found.sourceUrl()));
        setStatus(found.note() != null ? found.note() : "Nalezeno. Text můžete před uložením upravit.");
        // the source may propose the category itself (a language model does); otherwise guess from the text
        Category proposed = context.annotations().findCategoryByName(found.suggestedCategory());
        if (proposed != null) {
            suggest(proposed, "zdrojem informací");
        } else {
            suggestFromText(found.summary());
        }
    }

    /**
     * Lets the user choose between Wikipedia and a language model (API key).
     */
    @FXML
    private void onOpenSettings() {
        context.openLookupSettings(getStage());
        providerHintLabel.setText(context.infoProvider().describe());
        fitToContent();
    }

    /**
     * Shows how the lookup went; the dialog grows when the text needs more lines.
     */
    private void setStatus(String text) {
        statusLabel.setText(text);
        fitToContent();
    }

    @FXML
    private void onOpenSource() {
        context.openSource(source);
        sourceLink.setVisited(false);
    }

    @FXML
    private void onConfirm() {
        String text = infoArea.getText() == null ? "" : infoArea.getText().strip();
        Category category = categoryCombo.getValue() == NO_CATEGORY ? null : categoryCombo.getValue();
        context.annotations().storeInfo(document, element, text, text.isEmpty() ? null : source, category);
        confirm();
    }

    @Override
    protected void onDefaultAction() {
        // Enter in the search field starts the search, elsewhere it stores the form
        if (termField.isFocusWithin()) {
            startLookup();
        } else {
            onConfirm();
        }
    }

    @Override
    protected Node getInitialFocus() {
        return termField;
    }

    /**
     * Row of the list of categories: coloured dot and name.
     */
    private static final class CategoryListCell extends ListCell<Category> {

        @Override
        protected void updateItem(Category category, boolean empty) {
            super.updateItem(category, empty);
            if (empty || category == null) {
                setText(null);
                setGraphic(null);
            } else {
                setText(category.name());
                setGraphic(CategoryViews.dot(category == NO_CATEGORY ? null : category));
            }
        }
    }
}
