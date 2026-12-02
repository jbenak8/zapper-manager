package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.service.Formats;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * Common behaviour of the two editors: a list of groups on the left and a table with the items of the selected
 * group on the right. The FXML files of both editors use the same {@code fx:id}s and handler names.
 * <p>
 * The model classes use value based {@code equals}, two equal lines are legitimate, therefore everything here
 * works with positions (indices) and object identity, never with {@code equals}.
 *
 * @param <D> document type
 * @param <G> group type (group of pathogens or program)
 * @param <I> item type (pathogen or subprogram)
 */
public abstract class GroupedEditorController<D extends FrequencyDocument, G, I> {

    /**
     * Czech forms of a noun used in the texts of the editor.
     *
     * @param one        nominative singular ("skupina")
     * @param few        nominative plural for 2–4 ("skupiny")
     * @param many       genitive plural for 5 and more ("skupin")
     * @param accusative accusative singular ("skupinu")
     */
    protected record Noun(String one, String few, String many, String accusative) {

        String count(long count) {
            return Formats.plural(count, one, few, many);
        }
    }

    @FXML
    protected Label titleLabel;
    @FXML
    protected Label pathLabel;
    @FXML
    protected Label modifiedChip;
    @FXML
    protected Button warningsButton;
    @FXML
    protected Label statsLabel;

    @FXML
    protected TextField groupFilterField;
    @FXML
    protected ListView<G> groupList;
    @FXML
    protected Button renameGroupButton;
    @FXML
    protected Button duplicateGroupButton;
    @FXML
    protected Button moveGroupUpButton;
    @FXML
    protected Button moveGroupDownButton;
    @FXML
    protected Button deleteGroupButton;
    @FXML
    protected MenuItem renameGroupMenuItem;
    @FXML
    protected MenuItem duplicateGroupMenuItem;
    @FXML
    protected MenuItem groupToCatalogMenuItem;
    @FXML
    protected MenuItem deleteGroupMenuItem;

    @FXML
    protected Label groupTitleLabel;
    @FXML
    protected Label groupSubtitleLabel;
    @FXML
    protected TableView<I> itemTable;
    @FXML
    protected TableColumn<I, String> indexColumn;
    @FXML
    protected Button addItemButton;
    @FXML
    protected Button editItemButton;
    @FXML
    protected Button moveItemUpButton;
    @FXML
    protected Button moveItemDownButton;
    @FXML
    protected Button deleteItemButton;
    @FXML
    protected Button addToCatalogButton;
    @FXML
    protected MenuItem addItemMenuItem;
    @FXML
    protected MenuItem editItemMenuItem;
    @FXML
    protected MenuItem itemsToCatalogMenuItem;
    @FXML
    protected MenuItem deleteItemMenuItem;

    private AppContext context;
    private D document;
    private FilteredList<G> filteredGroups;
    private ObservableList<I> items = FXCollections.observableArrayList();
    private G currentGroup;
    /** True while this editor itself is changing the document, see {@link #changed()}. */
    private boolean selfChange;
    private final ChangeListener<Number> revisionListener = (observable, oldValue, newValue) -> onDocumentChanged();

    // ---------------------------------------------------------------------------- to be supplied by the editors

    protected abstract Noun groupNoun();

    protected abstract Noun itemNoun();

    protected abstract ObservableList<G> groupsOf(D document);

    protected abstract List<I> itemsOf(G group);

    protected abstract String groupName(G group);

    /** @return short text shown before the group name in the list (e.g. program number) or {@code null}. */
    protected abstract String groupPrefix(G group);

    /** @return number shown in the "#" column for the row with the given zero-based position. */
    protected abstract int rowNumber(int index);

    /** Sets the cell value factories of the columns specific for the editor. */
    protected abstract void configureColumns();

    /** @return new group entered by the user or {@code null} when cancelled. */
    protected abstract G promptNewGroup();

    /** @return true when the user renamed the group. */
    protected abstract boolean promptRenameGroup(G group);

    /** @return deep copy of the group. */
    protected abstract G copyGroup(G group);

    /** @return new item entered by the user (prefilled from the template, if any) or {@code null} when cancelled. */
    protected abstract I promptNewItem(G group, I template);

    /** @return edited copy of the item or {@code null} when cancelled. */
    protected abstract I promptEditItem(G group, I item);

    /** @return the given items of the group converted to a block of the catalog format. */
    protected abstract Group toCatalogBlock(G group, List<I> items);

    /** Called after groups were added, removed or reordered. */
    protected void groupsChanged() {
    }

    /** Called after items of the group were added, removed or reordered. */
    protected void itemsChanged(G group) {
    }

    /** Called whenever the header should reflect the current state of the document. */
    protected void updateHeaderExtras() {
    }

    // -------------------------------------------------------------------------------------------- initialising

    @FXML
    protected void initialize() {
        initGroupList();
        initItemTable();
        bindActions();
        showGroup(null);
    }

    private void initGroupList() {
        groupList.setCellFactory(list -> new GroupCell());
        groupList.setPlaceholder(new Label("Nic k zobrazení"));
        // invalidation listeners: they fire even when the newly selected group equals() the previous one
        groupList.getSelectionModel().selectedIndexProperty().addListener(observable -> syncCurrentGroup());
        groupList.getSelectionModel().selectedItemProperty().addListener(observable -> syncCurrentGroup());
        groupList.setOnKeyPressed(this::onGroupListKey);
        groupFilterField.textProperty().addListener((observable, oldValue, newValue) -> applyFilter());
    }

    private void onGroupListKey(KeyEvent event) {
        if (event.getCode() == KeyCode.F2) {
            onRenameGroup();
        } else if (event.getCode() == KeyCode.DELETE) {
            onDeleteGroup();
        }
    }

    private void initItemTable() {
        itemTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        itemTable.setRowFactory(table -> createItemRow());
        itemTable.setOnKeyPressed(this::onItemTableKey);
        indexColumn.setCellFactory(column -> new RowNumberCell());
        configureColumns();
    }

    /**
     * @return table row which opens the edit form on a double click.
     */
    private TableRow<I> createItemRow() {
        TableRow<I> row = new TableRow<>();
        row.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2 && !row.isEmpty()) {
                onEditItem();
            }
        });
        return row;
    }

    private void onItemTableKey(KeyEvent event) {
        if (event.getCode() == KeyCode.ENTER) {
            onEditItem();
            event.consume();
        } else if (event.getCode() == KeyCode.DELETE) {
            onDeleteItems();
        } else if (event.getCode() == KeyCode.INSERT) {
            onAddItem();
        }
    }

    /**
     * Enables the buttons and menu items only when they make sense for the current selection.
     */
    private void bindActions() {
        BooleanBinding noGroup = groupList.getSelectionModel().selectedIndexProperty().lessThan(0);
        BooleanBinding filtering = groupFilterField.textProperty().isNotEmpty();
        ObservableList<Integer> selectedRows = itemTable.getSelectionModel().getSelectedIndices();
        BooleanBinding noRow = Bindings.isEmpty(selectedRows);
        BooleanBinding notSingleRow = Bindings.size(selectedRows).isNotEqualTo(1);
        disableWhen(noGroup, renameGroupButton, duplicateGroupButton, deleteGroupButton, addItemButton,
                addToCatalogButton);
        disableWhen(noGroup, renameGroupMenuItem, duplicateGroupMenuItem, groupToCatalogMenuItem,
                deleteGroupMenuItem, addItemMenuItem, itemsToCatalogMenuItem);
        disableWhen(noGroup.or(filtering), moveGroupUpButton, moveGroupDownButton);
        disableWhen(notSingleRow, editItemButton);
        disableWhen(notSingleRow, editItemMenuItem);
        disableWhen(noRow, moveItemUpButton, moveItemDownButton, deleteItemButton);
        disableWhen(noRow, deleteItemMenuItem);
    }

    /**
     * Cell of the "#" column showing the number of the row.
     */
    private final class RowNumberCell extends TableCell<I, String> {

        private RowNumberCell() {
            getStyleClass().add("muted-cell");
        }

        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            setText(empty || getIndex() < 0 ? null : Integer.toString(rowNumber(getIndex())));
        }
    }

    private static void disableWhen(BooleanBinding condition, Node... nodes) {
        for (Node node : nodes) {
            if (node != null) {
                node.disableProperty().bind(condition);
            }
        }
    }

    private static void disableWhen(BooleanBinding condition, MenuItem... menuItems) {
        for (MenuItem menuItem : menuItems) {
            if (menuItem != null) {
                menuItem.disableProperty().bind(condition);
            }
        }
    }

    /**
     * Creates a text column showing a value computed from the row object.
     */
    protected static <T> void textColumn(TableColumn<T, String> column, Function<T, String> text) {
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(text.apply(cell.getValue())));
    }

    void init(AppContext context) {
        this.context = context;
    }

    protected AppContext context() {
        return context;
    }

    protected D document() {
        return document;
    }

    // ------------------------------------------------------------------------------------------------ document

    /**
     * Shows the given document in the editor; {@code null} detaches the editor from the previous document.
     */
    void setDocument(D newDocument) {
        if (document == newDocument) {
            return;
        }
        if (document != null) {
            document.revisionProperty().removeListener(revisionListener);
        }
        document = newDocument;
        groupFilterField.clear();
        if (newDocument == null) {
            filteredGroups = null;
            groupList.setItems(FXCollections.observableArrayList());
            showGroup(null);
            return;
        }
        filteredGroups = new FilteredList<>(groupsOf(newDocument));
        groupList.setItems(filteredGroups);
        newDocument.revisionProperty().addListener(revisionListener);
        updateHeader();
        if (filteredGroups.isEmpty()) {
            showGroup(null);
        } else {
            groupList.getSelectionModel().clearAndSelect(0);
            groupList.scrollTo(0);
            syncCurrentGroup();
        }
    }

    /**
     * Selects the given group and item, used when navigating from the search results.
     */
    void reveal(int groupIndex, int itemIndex) {
        if (document == null) {
            return;
        }
        groupFilterField.clear();
        if (groupIndex < 0 || groupIndex >= filteredGroups.size()) {
            return;
        }
        groupList.getSelectionModel().clearAndSelect(groupIndex);
        groupList.scrollTo(Math.max(0, groupIndex - 3));
        syncCurrentGroup();
        if (itemIndex >= 0 && itemIndex < items.size()) {
            selectRows(List.of(itemIndex));
            itemTable.requestFocus();
        } else {
            groupList.requestFocus();
        }
    }

    private void onDocumentChanged() {
        updateHeader();
        groupList.refresh();
        if (selfChange) {
            itemTable.refresh();
        } else {
            // somebody else changed the content (e.g. items were taken over into this catalog)
            List<Integer> selected = selectedRows();
            G group = currentGroup;
            currentGroup = null;
            showGroup(group);
            selected.removeIf(index -> index >= items.size());
            selectRows(selected);
        }
        updateGroupTitle();
    }

    /**
     * Marks the document as modified after a change made by this editor.
     */
    protected void changed() {
        selfChange = true;
        try {
            document.touch();
        } finally {
            selfChange = false;
        }
    }

    private void updateHeader() {
        titleLabel.setText(document.getName());
        pathLabel.setText(document.getPath() != null
                ? document.getPath().toAbsolutePath().toString()
                : "Nový soubor – zatím není uložen na disk");
        modifiedChip.setVisible(document.isDirty());
        modifiedChip.setManaged(document.isDirty());
        int warnings = document.getWarnings().size();
        warningsButton.setVisible(warnings > 0);
        warningsButton.setManaged(warnings > 0);
        warningsButton.setText(Formats.count(warnings) + " upozornění");
        statsLabel.setText(groupNoun().count(document.getGroupCount()) + Formats.SEPARATOR
                + itemNoun().count(document.getItemCount()));
        updateHeaderExtras();
    }

    @FXML
    protected void onShowWarnings() {
        if (document == null || document.getWarnings().isEmpty()) {
            return;
        }
        Dialogs.showDetails(context.window(), Dialogs.Kind.WARNING, "Upozornění k souboru " + document.getName(),
                "Při načítání byly nalezeny tyto nesrovnalosti. Ostatní obsah souboru je v pořádku; "
                        + "při uložení se soubor zapíše v čistém tvaru.",
                document.getWarnings());
    }

    // -------------------------------------------------------------------------------------------------- groups

    private void applyFilter() {
        if (filteredGroups == null) {
            return;
        }
        String wanted = Formats.normalize(groupFilterField.getText()).strip();
        G selected = currentGroup;
        filteredGroups.setPredicate(wanted.isEmpty() ? null
                : group -> Formats.normalize(groupName(group)).contains(wanted));
        int index = identityIndex(filteredGroups, selected);
        if (index >= 0) {
            groupList.getSelectionModel().clearAndSelect(index);
            groupList.scrollTo(index);
        } else if (!filteredGroups.isEmpty()) {
            groupList.getSelectionModel().clearAndSelect(0);
            groupList.scrollTo(0);
        } else {
            groupList.getSelectionModel().clearSelection();
        }
        syncCurrentGroup();
    }

    private void syncCurrentGroup() {
        int index = groupList.getSelectionModel().getSelectedIndex();
        G selected = groupList.getSelectionModel().getSelectedItem();
        showGroup(index >= 0 ? selected : null);
    }

    private void showGroup(G group) {
        if (group == currentGroup && group != null) {
            return;
        }
        currentGroup = group;
        items = group != null ? FXCollections.observableList(itemsOf(group)) : FXCollections.observableArrayList();
        itemTable.setItems(items);
        itemTable.getSelectionModel().clearSelection();
        itemTable.scrollTo(0);
        updateGroupTitle();
    }

    private void updateGroupTitle() {
        if (currentGroup == null) {
            groupTitleLabel.setText(document == null || groupsOf(document).isEmpty()
                    ? "Soubor je zatím prázdný" : "Není vybráno");
            groupSubtitleLabel.setText("Tlačítkem + vlevo založíte " + groupNoun().accusative() + ".");
            itemTable.setPlaceholder(new Label(""));
        } else {
            groupTitleLabel.setText(groupName(currentGroup));
            groupSubtitleLabel.setText(itemNoun().count(items.size()));
            itemTable.setPlaceholder(new Label("Zatím bez položek. Přidejte první tlačítkem Přidat."));
        }
    }

    private void selectGroup(G group) {
        int index = identityIndex(filteredGroups, group);
        if (index >= 0) {
            groupList.getSelectionModel().clearAndSelect(index);
            groupList.scrollTo(Math.max(0, index - 3));
        }
        syncCurrentGroup();
    }

    @FXML
    protected void onAddGroup() {
        if (document == null) {
            return;
        }
        G group = promptNewGroup();
        if (group == null) {
            return;
        }
        G after = currentGroup;
        groupFilterField.clear();
        ObservableList<G> groups = groupsOf(document);
        int position = after != null ? identityIndex(groups, after) + 1 : groups.size();
        groups.add(position, group);
        groupsChanged();
        changed();
        selectGroup(group);
        context.status("Přidáno: " + groupName(group));
    }

    @FXML
    protected void onRenameGroup() {
        if (currentGroup != null && promptRenameGroup(currentGroup)) {
            changed();
            updateGroupTitle();
        }
    }

    @FXML
    protected void onDuplicateGroup() {
        if (currentGroup == null) {
            return;
        }
        G copy = copyGroup(currentGroup);
        ObservableList<G> groups = groupsOf(document);
        groups.add(identityIndex(groups, currentGroup) + 1, copy);
        groupsChanged();
        changed();
        selectGroup(copy);
        context.status("Vytvořena kopie: " + groupName(copy));
    }

    @FXML
    protected void onDeleteGroup() {
        G group = currentGroup;
        if (group == null) {
            return;
        }
        int count = itemsOf(group).size();
        String message = "„" + groupName(group) + "“" + (count > 0 ? " včetně obsahu (" + itemNoun().count(count)
                + ")" : "") + " se odstraní ze souboru " + document.getName()
                + ". Na disku se změna projeví až po uložení.";
        if (!Dialogs.confirm(context.window(), Dialogs.Kind.DANGER, "Smazat " + groupNoun().accusative() + "?",
                message, "Smazat")) {
            return;
        }
        int filteredIndex = identityIndex(filteredGroups, group);
        ObservableList<G> groups = groupsOf(document);
        groups.remove(identityIndex(groups, group));
        groupsChanged();
        changed();
        if (filteredGroups.isEmpty()) {
            groupList.getSelectionModel().clearSelection();
        } else {
            groupList.getSelectionModel().clearAndSelect(Math.min(filteredIndex, filteredGroups.size() - 1));
        }
        syncCurrentGroup();
        context.status("Smazáno: " + groupName(group));
    }

    @FXML
    protected void onMoveGroupUp() {
        moveGroup(-1);
    }

    @FXML
    protected void onMoveGroupDown() {
        moveGroup(1);
    }

    private void moveGroup(int direction) {
        G group = currentGroup;
        if (group == null || !groupFilterField.getText().isEmpty()) {
            return;
        }
        ObservableList<G> groups = groupsOf(document);
        int index = identityIndex(groups, group);
        int target = index + direction;
        if (target < 0 || target >= groups.size()) {
            return;
        }
        groups.remove(index);
        groups.add(target, group);
        groupsChanged();
        changed();
        selectGroup(group);
    }

    @FXML
    protected void onAddGroupToCatalog() {
        if (currentGroup != null) {
            context.addToCatalog(List.of(toCatalogBlock(currentGroup, itemsOf(currentGroup))));
        }
    }

    // --------------------------------------------------------------------------------------------------- items

    private List<Integer> selectedRows() {
        List<Integer> selected = new ArrayList<>(itemTable.getSelectionModel().getSelectedIndices());
        selected.removeIf(index -> index == null || index < 0 || index >= items.size());
        selected.sort(Comparator.naturalOrder());
        return selected;
    }

    private void selectRows(List<Integer> rows) {
        itemTable.getSelectionModel().clearSelection();
        for (int row : rows) {
            itemTable.getSelectionModel().select(row);
        }
        if (!rows.isEmpty()) {
            itemTable.scrollTo(Math.max(0, rows.get(0) - 3));
            itemTable.getFocusModel().focus(rows.get(0));
        }
    }

    @FXML
    protected void onAddItem() {
        if (currentGroup == null) {
            return;
        }
        List<Integer> selected = selectedRows();
        I template = null;
        if (!selected.isEmpty()) {
            template = items.get(selected.get(selected.size() - 1));
        } else if (!items.isEmpty()) {
            template = items.get(items.size() - 1);
        }
        I item = promptNewItem(currentGroup, template);
        if (item == null) {
            return;
        }
        int position = selected.isEmpty() ? items.size() : selected.get(selected.size() - 1) + 1;
        items.add(position, item);
        itemsChanged(currentGroup);
        changed();
        selectRows(List.of(position));
    }

    @FXML
    protected void onEditItem() {
        List<Integer> selected = selectedRows();
        if (currentGroup == null || selected.size() != 1) {
            return;
        }
        int row = selected.get(0);
        I edited = promptEditItem(currentGroup, items.get(row));
        if (edited == null) {
            return;
        }
        items.set(row, edited);
        itemsChanged(currentGroup);
        changed();
        selectRows(List.of(row));
    }

    @FXML
    protected void onDeleteItems() {
        List<Integer> selected = selectedRows();
        if (currentGroup == null || selected.isEmpty()) {
            return;
        }
        String message = "Odstraní se " + itemNoun().count(selected.size()) + " (" + groupName(currentGroup)
                + "). Na disku se změna projeví až po uložení.";
        if (!Dialogs.confirm(context.window(), Dialogs.Kind.DANGER, "Smazat vybrané řádky?", message, "Smazat")) {
            return;
        }
        for (int i = selected.size() - 1; i >= 0; i--) {
            items.remove((int) selected.get(i));
        }
        itemsChanged(currentGroup);
        changed();
        int next = Math.min(selected.get(0), items.size() - 1);
        selectRows(next >= 0 ? List.of(next) : List.of());
        context.status("Smazáno: " + itemNoun().count(selected.size()));
    }

    @FXML
    protected void onMoveItemsUp() {
        moveItems(-1);
    }

    @FXML
    protected void onMoveItemsDown() {
        moveItems(1);
    }

    private void moveItems(int direction) {
        List<Integer> selected = selectedRows();
        if (currentGroup == null || selected.isEmpty()) {
            return;
        }
        int edge = direction < 0 ? selected.get(0) : selected.get(selected.size() - 1);
        if (edge + direction < 0 || edge + direction >= items.size()) {
            return;
        }
        // rows are swapped starting from the side they move to, so that they do not overtake each other
        List<Integer> order = direction > 0 ? selected.reversed() : selected;
        for (int row : order) {
            I moved = items.get(row);
            items.set(row, items.get(row + direction));
            items.set(row + direction, moved);
        }
        itemsChanged(currentGroup);
        changed();
        List<Integer> moved = new ArrayList<>();
        for (int row : selected) {
            moved.add(row + direction);
        }
        selectRows(moved);
    }

    /**
     * Takes the selected items over into a catalog; the whole group when nothing is selected.
     */
    @FXML
    protected void onAddToCatalog() {
        if (currentGroup == null) {
            return;
        }
        List<Integer> selected = selectedRows();
        if (selected.isEmpty()) {
            onAddGroupToCatalog();
            return;
        }
        List<I> chosen = new ArrayList<>();
        for (int row : selected) {
            chosen.add(items.get(row));
        }
        context.addToCatalog(List.of(toCatalogBlock(currentGroup, chosen)));
    }

    // ------------------------------------------------------------------------------------------------- helpers

    /**
     * @return position of exactly this object in the list, -1 when it is not there.
     */
    protected static <T> int identityIndex(List<T> list, T wanted) {
        if (list == null || wanted == null) {
            return -1;
        }
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == wanted) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Row of the group list: optional prefix, name and the number of items.
     */
    private final class GroupCell extends ListCell<G> {

        private final Label prefix = new Label();
        private final Label name = new Label();
        private final Label count = new Label();
        private final HBox box = new HBox(prefix, name, count);

        GroupCell() {
            box.getStyleClass().add("group-cell");
            prefix.getStyleClass().add("group-number");
            prefix.setMinWidth(Region.USE_PREF_SIZE);
            count.getStyleClass().add("group-count");
            count.setMinWidth(Region.USE_PREF_SIZE);
            name.setMaxWidth(Double.MAX_VALUE);
            name.setTextOverrun(OverrunStyle.ELLIPSIS);
            HBox.setHgrow(name, Priority.ALWAYS);
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(G group, boolean empty) {
            super.updateItem(group, empty);
            if (empty || group == null) {
                setGraphic(null);
                return;
            }
            String prefixText = groupPrefix(group);
            prefix.setText(prefixText);
            prefix.setVisible(prefixText != null);
            prefix.setManaged(prefixText != null);
            name.setText(groupName(group));
            count.setText(Formats.count(itemsOf(group).size()));
            setGraphic(box);
        }
    }
}
