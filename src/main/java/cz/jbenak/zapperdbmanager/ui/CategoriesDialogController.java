package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.service.Formats;
import cz.jbenak.zapperdbmanager.store.Category;
import io.github.palexdev.materialfx.controls.MFXTextField;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.paint.Color;

/**
 * Controller of {@code categories-dialog.fxml}: the list of categories can be extended, renamed, recoloured,
 * reordered and shortened. Every change is stored in the program database immediately.
 */
public class CategoriesDialogController extends DialogController {

    /** Colours offered to new categories, one after another. */
    private static final String[] NEW_COLORS = {"#3E63DD", "#E54666", "#46A758", "#FFB224", "#8E4EC6", "#12A594",
            "#F76B15", "#8B8D98"};
    private static final String NEW_NAME = "Nová kategorie";

    @FXML
    private ListView<Category> categoryList;
    @FXML
    private MFXTextField nameField;
    @FXML
    private ColorPicker colorPicker;
    @FXML
    private Button saveButton;
    @FXML
    private Button moveUpButton;
    @FXML
    private Button moveDownButton;
    @FXML
    private Button deleteButton;
    @FXML
    private Label messageLabel;

    private AppContext context;

    @FXML
    private void initialize() {
        showMessage(messageLabel, null, true);
        categoryList.setCellFactory(list -> new CategoryCell());
        categoryList.getSelectionModel().selectedItemProperty().addListener(
                (observable, oldValue, newValue) -> showSelected());
        showSelected();
    }

    void configure(AppContext context) {
        this.context = context;
        categoryList.setItems(context.annotations().getCategories());
        if (!categoryList.getItems().isEmpty()) {
            categoryList.getSelectionModel().select(0);
        }
    }

    private Category selected() {
        return categoryList.getSelectionModel().getSelectedItem();
    }

    /**
     * Fills the form with the selected category.
     */
    private void showSelected() {
        Category category = selected();
        boolean none = category == null;
        for (Node node : new Node[]{nameField, colorPicker, saveButton, moveUpButton, moveDownButton, deleteButton}) {
            node.setDisable(none);
        }
        nameField.setText(none ? "" : category.name());
        colorPicker.setValue(none ? Color.GRAY : Color.web(CategoryViews.safeColor(category.color())));
        showMessage(messageLabel, null, true);
    }

    private void select(long id) {
        for (int i = 0; i < categoryList.getItems().size(); i++) {
            if (categoryList.getItems().get(i).id() == id) {
                categoryList.getSelectionModel().clearAndSelect(i);
                categoryList.scrollTo(i);
                return;
            }
        }
    }

    @FXML
    private void onAdd() {
        String name = NEW_NAME;
        int number = 2;
        while (context.annotations().findCategoryByName(name) != null) {
            name = NEW_NAME + " " + number++;
        }
        String color = NEW_COLORS[categoryList.getItems().size() % NEW_COLORS.length];
        Category created = context.annotations().addCategory(name, color);
        if (created != null) {
            select(created.id());
            nameField.requestFocus();
            nameField.selectAll();
        }
    }

    @FXML
    private void onSave() {
        Category category = selected();
        if (category == null) {
            return;
        }
        String error = context.annotations().validateCategoryName(nameField.getText(), category);
        if (error != null) {
            showMessage(messageLabel, error, true);
            return;
        }
        context.annotations().updateCategory(category.withName(nameField.getText().strip())
                .withColor(CategoryViews.toWeb(colorPicker.getValue())));
        select(category.id());
    }

    @FXML
    private void onMoveUp() {
        move(-1);
    }

    @FXML
    private void onMoveDown() {
        move(1);
    }

    private void move(int direction) {
        Category category = selected();
        if (category != null) {
            context.annotations().moveCategory(category, direction);
            select(category.id());
        }
    }

    @FXML
    private void onDelete() {
        Category category = selected();
        if (category == null) {
            return;
        }
        int usages = context.annotations().countUsages(category);
        String message = usages == 0
                ? "Kategorie „" + category.name() + "“ není přiřazena žádnému uloženému řádku."
                : "Kategorie „" + category.name() + "“ je přiřazena u "
                + Formats.plural(usages, "řádku", "řádků", "řádků") + ". Ty zůstanou bez kategorie.";
        if (!Dialogs.confirm(getStage(), Dialogs.Kind.DANGER, "Smazat kategorii?", message, "Smazat")) {
            return;
        }
        int index = categoryList.getSelectionModel().getSelectedIndex();
        context.annotations().deleteCategory(category, context.workspace().getDocuments());
        if (!categoryList.getItems().isEmpty()) {
            categoryList.getSelectionModel().clearAndSelect(Math.min(index, categoryList.getItems().size() - 1));
        }
        showSelected();
    }

    @Override
    protected void onDefaultAction() {
        onSave();
    }

    @Override
    protected Node getInitialFocus() {
        return categoryList;
    }

    /**
     * Row of the list: coloured dot and name.
     */
    private static final class CategoryCell extends ListCell<Category> {

        @Override
        protected void updateItem(Category category, boolean empty) {
            super.updateItem(category, empty);
            if (empty || category == null) {
                setText(null);
                setGraphic(null);
            } else {
                setText(category.name());
                setGraphic(CategoryViews.dot(category));
            }
        }
    }
}
