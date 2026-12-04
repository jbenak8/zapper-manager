package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.service.AnnotationService;
import cz.jbenak.zapperdbmanager.service.CatalogConverter;
import cz.jbenak.zapperdbmanager.service.Formats;
import cz.jbenak.zapperdbmanager.service.SearchService.GroupHit;
import cz.jbenak.zapperdbmanager.service.SearchService.ItemHit;
import cz.jbenak.zapperdbmanager.service.SearchService.SearchResult;
import cz.jbenak.zapperdbmanager.store.Category;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableCell;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableRow;
import javafx.scene.control.TreeTableView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Controller of {@code search-view.fxml}: results of the search across all loaded files. Found groups and
 * single items can be taken over into a catalog from here.
 */
public class SearchController {

    /** Up to this number of groups the results are shown expanded. */
    private static final int AUTO_EXPAND_LIMIT = 60;

    /**
     * Row of the result tree.
     *
     * @param group found group or program
     * @param item  found item, {@code null} for the row of the group itself
     */
    private record Row(GroupHit group, ItemHit item) {

        boolean isGroup() {
            return item == null;
        }
    }

    @FXML
    private Label titleLabel;
    @FXML
    private Label summaryLabel;
    @FXML
    private Label selectionLabel;
    @FXML
    private TreeTableView<Row> resultTree;
    @FXML
    private TreeTableColumn<Row, String> nameColumn;
    @FXML
    private TreeTableColumn<Row, String> frequencyColumn;
    @FXML
    private TreeTableColumn<Row, String> durationColumn;
    @FXML
    private TreeTableColumn<Row, String> fileColumn;
    @FXML
    private TreeTableColumn<Row, String> categoryColumn;
    @FXML
    private MenuButton categoryMenuButton;
    @FXML
    private Button openButton;
    @FXML
    private Button addToCatalogButton;
    @FXML
    private MenuItem addToCatalogMenuItem;
    @FXML
    private MenuItem openMenuItem;

    private AppContext context;

    @FXML
    private void initialize() {
        resultTree.setRoot(new TreeItem<>());
        resultTree.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        resultTree.setPlaceholder(new Label("Nic nenalezeno. Zkuste jiný nebo kratší výraz."));

        textColumn(nameColumn, row -> row.isGroup() ? row.group().name() : row.item().name());
        textColumn(frequencyColumn, row -> row.isGroup() ? describeGroup(row.group()) : row.item().frequency());
        textColumn(durationColumn, row -> row.isGroup() ? "" : row.item().duration());
        textColumn(fileColumn, row -> row.group().document().getName());
        textColumn(categoryColumn, row -> {
            Category category = categoryOf(row);
            return category == null ? "" : category.name();
        });
        categoryColumn.setCellFactory(column -> new CategoryCell());

        resultTree.setRowFactory(tree -> new ResultRow());
        resultTree.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                onOpenSelected();
                event.consume();
            }
        });

        ObservableList<TreeItem<Row>> selected = resultTree.getSelectionModel().getSelectedItems();
        BooleanBinding nothingSelected = Bindings.isEmpty(selected);
        BooleanBinding notSingle = Bindings.size(selected).isNotEqualTo(1);
        addToCatalogButton.disableProperty().bind(nothingSelected);
        addToCatalogMenuItem.disableProperty().bind(nothingSelected);
        openButton.disableProperty().bind(notSingle);
        openMenuItem.disableProperty().bind(notSingle);
        categoryMenuButton.disableProperty().bind(nothingSelected);
        selected.addListener((ListChangeListener<TreeItem<Row>>) change -> updateSelectionLabel());
        updateSelectionLabel();
    }

    /**
     * Row of the result tree: rows of groups are highlighted, a double click on an item shows it in its file.
     */
    private final class ResultRow extends TreeTableRow<Row> {

        private ResultRow() {
            setOnMouseClicked(event -> {
                boolean doubleClick = event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2;
                if (doubleClick && !isEmpty() && getItem() != null && !getItem().isGroup()) {
                    onOpenSelected();
                }
            });
        }

        @Override
        protected void updateItem(Row item, boolean empty) {
            super.updateItem(item, empty);
            getStyleClass().remove("group-row");
            if (!empty && item != null && item.isGroup()) {
                getStyleClass().add("group-row");
            }
        }
    }

    private static void textColumn(TreeTableColumn<Row, String> column, Function<Row, String> text) {
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(
                cell.getValue() == null || cell.getValue().getValue() == null ? "" : text.apply(cell.getValue().getValue())));
    }

    private static String describeGroup(GroupHit hit) {
        boolean program = hit.group() instanceof Program;
        String total = program
                ? Formats.plural(hit.totalItems(), "podprogram", "podprogramy", "podprogramů")
                : Formats.plural(hit.totalItems(), "položka", "položky", "položek");
        if (hit.isWholeGroup()) {
            return (program ? "celý program  •  " : "celá skupina  •  ") + total;
        }
        return Formats.plural(hit.items().size(), "shoda", "shody", "shod") + " z " + Formats.count(hit.totalItems());
    }

    void init(AppContext context) {
        this.context = context;
        context.annotations().getCategories().addListener((ListChangeListener<Category>) change -> {
            rebuildCategoryMenu();
            resultTree.refresh();
        });
        rebuildCategoryMenu();
    }

    private void rebuildCategoryMenu() {
        CategoryViews.fill(categoryMenuButton.getItems(), context.annotations().getCategories(),
                this::assignCategory, () -> context.manageCategories());
    }

    /**
     * @return the row of a file which a result row stands for and which can carry a category: the group or
     * program, or the pathogen; {@code null} for a subprogram (it has no name of its own)
     */
    private static Object elementOf(Row row) {
        if (row.isGroup()) {
            return row.group().group();
        }
        return AnnotationService.nameOf(row.item().item()) == null ? null : row.item().item();
    }

    private Category categoryOf(Row row) {
        Object element = row == null ? null : elementOf(row);
        return element == null || context == null ? null
                : context.annotations().categoryOf(row.group().document(), element);
    }

    /**
     * Sets the category of all selected result rows, in whichever files they are.
     */
    private void assignCategory(Category category) {
        Map<FrequencyDocument, List<Object>> byDocument = new IdentityHashMap<>();
        int count = 0;
        for (TreeItem<Row> selected : resultTree.getSelectionModel().getSelectedItems()) {
            Object element = selected == null || selected.getValue() == null ? null : elementOf(selected.getValue());
            if (element != null) {
                byDocument.computeIfAbsent(selected.getValue().group().document(), key -> new ArrayList<>()).add(element);
                count++;
            }
        }
        byDocument.forEach((document, elements) -> context.annotations().setCategory(document, elements, category));
        resultTree.refresh();
        context.status((category == null ? "Kategorie zrušena" : "Kategorie „" + category.name() + "“ přiřazena")
                + ": " + Formats.plural(count, "řádek", "řádky", "řádků"));
    }

    /**
     * Cell of the "Kategorie" column: coloured dot and the name of the category.
     */
    private final class CategoryCell extends TreeTableCell<Row, String> {

        @Override
        protected void updateItem(String name, boolean empty) {
            super.updateItem(name, empty);
            Row row = empty || getTableRow() == null ? null : getTableRow().getItem();
            CategoryViews.show(this, categoryOf(row));
        }
    }

    private static String title(String query, String categoryName) {
        if (query.isEmpty()) {
            return "Řádky kategorie „" + categoryName + "“";
        }
        String title = "Výsledky hledání „" + query + "“";
        return categoryName == null ? title : title + " v kategorii „" + categoryName + "“";
    }

    /**
     * Shows the given result of a search.
     *
     * @param categoryName name of the category the search was restricted to, {@code null} for none
     */
    void show(SearchResult result, String categoryName) {
        titleLabel.setText(title(result.query() == null ? "" : result.query().strip(), categoryName));
        if (result.isEmpty()) {
            summaryLabel.setText("Nic nenalezeno v žádném z načtených souborů.");
        } else {
            summaryLabel.setText("Nalezeno: " + Formats.plural(result.groups().size(), "skupina", "skupiny", "skupin")
                    + Formats.SEPARATOR + Formats.plural(result.itemCount(), "položka", "položky", "položek")
                    + Formats.SEPARATOR + Formats.plural(result.fileCount(), "soubor", "soubory", "souborů"));
        }
        boolean expand = result.groups().size() <= AUTO_EXPAND_LIMIT;
        List<TreeItem<Row>> groupItems = new ArrayList<>(result.groups().size());
        for (GroupHit hit : result.groups()) {
            TreeItem<Row> groupItem = new TreeItem<>(new Row(hit, null));
            List<TreeItem<Row>> children = new ArrayList<>(hit.items().size());
            for (ItemHit item : hit.items()) {
                children.add(new TreeItem<>(new Row(hit, item)));
            }
            groupItem.getChildren().setAll(children);
            groupItem.setExpanded(expand);
            groupItems.add(groupItem);
        }
        resultTree.getSelectionModel().clearSelection();
        resultTree.getRoot().getChildren().setAll(groupItems);
        resultTree.scrollTo(0);
    }

    private void updateSelectionLabel() {
        int groups = 0;
        int items = 0;
        for (TreeItem<Row> selected : resultTree.getSelectionModel().getSelectedItems()) {
            if (selected == null || selected.getValue() == null) {
                continue;
            }
            if (selected.getValue().isGroup()) {
                groups++;
            } else {
                items++;
            }
        }
        if (groups == 0 && items == 0) {
            selectionLabel.setText("Označte skupiny nebo jednotlivé položky (i více najednou pomocí Ctrl a Shift) "
                    + "a převezměte je do katalogu.");
        } else {
            selectionLabel.setText("Vybráno: " + Formats.plural(groups, "celá skupina", "celé skupiny", "celých skupin")
                    + Formats.SEPARATOR + Formats.plural(items, "jednotlivá položka", "jednotlivé položky", "jednotlivých položek"));
        }
    }

    @FXML
    private void onExpandAll() {
        setExpanded(true);
    }

    @FXML
    private void onCollapseAll() {
        setExpanded(false);
    }

    private void setExpanded(boolean expanded) {
        resultTree.getSelectionModel().clearSelection();
        for (TreeItem<Row> item : resultTree.getRoot().getChildren()) {
            item.setExpanded(expanded);
        }
    }

    /**
     * Shows the selected row in the editor of its file.
     */
    @FXML
    private void onOpenSelected() {
        TreeItem<Row> selected = resultTree.getSelectionModel().getSelectedItem();
        if (selected == null || selected.getValue() == null) {
            return;
        }
        Row row = selected.getValue();
        context.navigate(row.group().document(), row.group().groupIndex(),
                row.isGroup() ? -1 : row.item().itemIndex());
    }

    /**
     * Takes the selection over into a catalog: a selected group row means the whole group, selected item rows
     * mean just those items (kept under the name of their group).
     */
    @FXML
    private void onAddToCatalog() {
        // identity maps: hits are told apart by the object, not by (expensive, value based) equals
        List<GroupHit> order = new ArrayList<>();
        Map<GroupHit, List<ItemHit>> chosen = new IdentityHashMap<>();
        Map<GroupHit, Boolean> whole = new IdentityHashMap<>();
        for (TreeItem<Row> selected : resultTree.getSelectionModel().getSelectedItems()) {
            if (selected == null || selected.getValue() == null) {
                continue;
            }
            Row row = selected.getValue();
            List<ItemHit> items = chosen.get(row.group());
            if (items == null) {
                items = new ArrayList<>();
                chosen.put(row.group(), items);
                order.add(row.group());
            }
            if (row.isGroup()) {
                whole.put(row.group(), Boolean.TRUE);
            } else {
                items.add(row.item());
            }
        }
        List<Group> blocks = new ArrayList<>();
        for (GroupHit hit : order) {
            blocks.add(toBlock(hit, whole.containsKey(hit) ? null : chosen.get(hit)));
        }
        context.addToCatalog(blocks);
    }

    /**
     * @param items chosen items or {@code null} for the whole group
     */
    private static Group toBlock(GroupHit hit, List<ItemHit> items) {
        if (hit.group() instanceof Program program) {
            if (items == null) {
                return CatalogConverter.toGroup(program);
            }
            List<Subprogram> subprograms = new ArrayList<>();
            for (ItemHit item : items) {
                subprograms.add((Subprogram) item.item());
            }
            return CatalogConverter.toGroup(program, subprograms);
        }
        Group group = (Group) hit.group();
        if (items == null) {
            return CatalogConverter.copyOf(group);
        }
        List<Pathogen> pathogens = new ArrayList<>();
        for (ItemHit item : items) {
            pathogens.add((Pathogen) item.item());
        }
        return CatalogConverter.groupOf(group.getName(), pathogens);
    }
}
