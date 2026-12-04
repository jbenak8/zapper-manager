package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.Annotation;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.service.AnnotationService;
import cz.jbenak.zapperdbmanager.service.CategoryFilter;
import cz.jbenak.zapperdbmanager.service.Formats;
import cz.jbenak.zapperdbmanager.store.Category;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.kordamp.ikonli.javafx.FontIcon;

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
    protected MenuItem groupInfoMenuItem;
    @FXML
    protected Menu groupCategoryMenu;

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
    protected Button infoButton;
    @FXML
    protected MenuButton categoryMenuButton;
    @FXML
    protected MenuItem addItemMenuItem;
    @FXML
    protected MenuItem editItemMenuItem;
    @FXML
    protected MenuItem itemsToCatalogMenuItem;
    @FXML
    protected MenuItem deleteItemMenuItem;
    @FXML
    protected MenuItem itemInfoMenuItem;
    @FXML
    protected Menu itemCategoryMenu;

    @FXML
    protected Node infoBox;
    @FXML
    protected Label infoTitleLabel;
    @FXML
    protected Label infoCategoryLabel;
    @FXML
    protected Label infoTextLabel;
    @FXML
    protected Hyperlink infoSourceLink;

    private AppContext context;
    private D document;
    private FilteredList<G> filteredGroups;
    /** Items of the current group: a view of the list inside of the model. */
    private ObservableList<I> items = FXCollections.observableArrayList();
    /** What the table shows: all items, or only those of the chosen category. */
    private FilteredList<I> visibleItems = new FilteredList<>(items);
    private G currentGroup;
    /** True while this editor itself is changing the document, see {@link #changed()}. */
    private boolean selfChange;
    private final BooleanProperty groupsFiltered = new SimpleBooleanProperty();
    private final BooleanProperty itemsFiltered = new SimpleBooleanProperty();
    private final ChangeListener<Number> revisionListener = (observable, oldValue, newValue) -> onDocumentChanged();

    // ---------------------------------------------------------------------------- to be supplied by the editors

    protected abstract Noun groupNoun();

    protected abstract Noun itemNoun();

    protected abstract ObservableList<G> groupsOf(D document);

    protected abstract List<I> itemsOf(G group);

    protected abstract String groupName(G group);

    /** @return number of the group shown in the list: the stored program number or the position of the group. */
    protected abstract String groupNumber(G group);

    /** @return number shown in the "#" column for the row with the given zero-based position. */
    protected abstract int rowNumber(int index);

    /** @return true when the items have names and therefore can carry a category and information. */
    protected abstract boolean itemsAnnotatable();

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
        itemTable.getSelectionModel().getSelectedIndices().addListener(
                (ListChangeListener<Integer>) change -> updateInfoBox());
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
        ObservableList<Integer> selectedRows = itemTable.getSelectionModel().getSelectedIndices();
        BooleanBinding noRow = Bindings.isEmpty(selectedRows);
        BooleanBinding notSingleRow = Bindings.size(selectedRows).isNotEqualTo(1);
        disableWhen(noGroup, renameGroupButton, duplicateGroupButton, deleteGroupButton, addItemButton,
                addToCatalogButton, infoButton, categoryMenuButton);
        disableWhen(noGroup, renameGroupMenuItem, duplicateGroupMenuItem, groupToCatalogMenuItem,
                deleteGroupMenuItem, addItemMenuItem, itemsToCatalogMenuItem, groupInfoMenuItem, groupCategoryMenu);
        // the order cannot be changed while only a part of the list is shown
        disableWhen(noGroup.or(groupsFiltered), moveGroupUpButton, moveGroupDownButton);
        disableWhen(notSingleRow, editItemButton);
        disableWhen(notSingleRow, editItemMenuItem);
        disableWhen(noRow, deleteItemButton);
        disableWhen(noRow.or(itemsFiltered), moveItemUpButton, moveItemDownButton);
        disableWhen(noRow, deleteItemMenuItem, itemInfoMenuItem, itemCategoryMenu);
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
            boolean shown = !empty && getIndex() >= 0 && getIndex() < visibleItems.size();
            setText(shown ? Integer.toString(rowNumber(visibleItems.getSourceIndex(getIndex()))) : null);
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
        context.categoryFilterProperty().addListener((observable, oldValue, newValue) -> applyFilter());
        context.annotations().getCategories().addListener((ListChangeListener<Category>) change -> {
            rebuildCategoryMenus();
            refreshAnnotations();
        });
        rebuildCategoryMenus();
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
        applyFilter();
        if (!filteredGroups.isEmpty()) {
            groupList.getSelectionModel().clearAndSelect(0);
            groupList.scrollTo(0);
            syncCurrentGroup();
        }
    }

    /**
     * Selects the given group and item, used when navigating from the search results.
     *
     * @param groupIndex position of the group in the document
     * @param itemIndex  position of the item in the group, negative for none
     */
    void reveal(int groupIndex, int itemIndex) {
        if (document == null) {
            return;
        }
        groupFilterField.clear();
        ObservableList<G> groups = groupsOf(document);
        if (groupIndex < 0 || groupIndex >= groups.size()) {
            return;
        }
        int listIndex = identityIndex(filteredGroups, groups.get(groupIndex));
        if (listIndex < 0) {
            return;
        }
        groupList.getSelectionModel().clearAndSelect(listIndex);
        groupList.scrollTo(Math.max(0, listIndex - 3));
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
        if (selfChange) {
            groupList.refresh();
            itemTable.refresh();
            updateGroupTitle();
            updateInfoBox();
        } else {
            // somebody else changed the content: items were taken over into this catalog, a category was set...
            refreshAnnotations();
        }
    }

    /**
     * Shows the current state of the model again, keeping the selection where possible.
     */
    private void refreshAnnotations() {
        if (document == null) {
            return;
        }
        List<Integer> selected = selectedRows();
        G group = currentGroup;
        if (!currentFilter().isAll()) {
            // rows may have entered or left the chosen category
            applyFilter();
            group = currentGroup;
        }
        groupList.refresh();
        currentGroup = null;
        showGroup(group);
        // the same row objects are shown again: the cells have to recompute what they show
        itemTable.refresh();
        selected.removeIf(index -> index >= items.size());
        selectRows(selected);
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

    // -------------------------------------------------------------------------------- categories, information

    private CategoryFilter currentFilter() {
        return context == null ? CategoryFilter.ALL : context.getCategoryFilter();
    }

    private Long categoryId(Object element) {
        Annotation annotation = document == null ? null : document.getAnnotation(element);
        return annotation == null ? null : annotation.getCategoryId();
    }

    /**
     * @return category of a group or an item, {@code null} when it has none.
     */
    protected Category categoryOf(Object element) {
        return context == null || document == null ? null : context.annotations().categoryOf(document, element);
    }

    /**
     * @return looked-up information of a group or an item, {@code null} when there is none.
     */
    protected String infoOf(Object element) {
        Annotation annotation = document == null ? null : document.getAnnotation(element);
        return annotation == null ? null : annotation.getInfo();
    }

    /**
     * A group passes the category filter when it has the category itself or contains an item which has it.
     */
    private boolean groupPassesCategory(G group, CategoryFilter filter) {
        if (filter.isAll() || filter.matches(categoryId(group))) {
            return true;
        }
        if (itemsAnnotatable()) {
            for (I item : itemsOf(group)) {
                if (filter.matches(categoryId(item))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Rows the category actions apply to: the selected items when they can carry a category, else the group.
     */
    private List<Object> annotationTargets() {
        List<Object> targets = new ArrayList<>();
        if (itemsAnnotatable()) {
            for (int row : selectedRows()) {
                targets.add(items.get(row));
            }
        }
        if (targets.isEmpty() && currentGroup != null) {
            targets.add(currentGroup);
        }
        return targets;
    }

    private void rebuildCategoryMenus() {
        if (context == null) {
            return;
        }
        List<Category> categories = context.annotations().getCategories();
        Runnable manage = () -> context.manageCategories();
        if (categoryMenuButton != null) {
            CategoryViews.fill(categoryMenuButton.getItems(), categories,
                    category -> assignCategory(annotationTargets(), category), manage);
        }
        CategoryViews.fill(groupCategoryMenu, categories,
                category -> assignCategory(currentGroup == null ? List.of() : List.of(currentGroup), category), manage);
        CategoryViews.fill(itemCategoryMenu, categories, category -> {
            List<Object> selected = new ArrayList<>();
            for (int row : selectedRows()) {
                selected.add(items.get(row));
            }
            assignCategory(selected, category);
        }, manage);
    }

    private void assignCategory(List<?> targets, Category category) {
        if (document == null || targets.isEmpty()) {
            return;
        }
        context.annotations().setCategory(document, targets, category);
        context.status((category == null ? "Kategorie zrušena" : "Kategorie „" + category.name() + "“ přiřazena")
                + ": " + Formats.plural(targets.size(), "řádek", "řádky", "řádků"));
    }

    /**
     * Looks up (or shows the stored) information about the name of the selected item, or of the group when
     * no item is selected or the items have no names.
     */
    @FXML
    protected void onShowInfo() {
        List<Object> targets = annotationTargets();
        if (document != null && !targets.isEmpty()) {
            context.showInfo(document, targets.getFirst());
        }
    }

    @FXML
    protected void onShowGroupInfo() {
        if (document != null && currentGroup != null) {
            context.showInfo(document, currentGroup);
        }
    }

    @FXML
    protected void onOpenInfoSource() {
        List<Object> targets = annotationTargets();
        Annotation annotation = targets.isEmpty() ? null : document.getAnnotation(targets.getFirst());
        if (annotation != null) {
            context.openSource(annotation.getInfoSource());
        }
    }

    /**
     * Shows the stored information of the selected row below the table.
     */
    private void updateInfoBox() {
        if (infoBox == null) {
            return;
        }
        List<Object> targets = document == null ? List.of() : annotationTargets();
        Annotation annotation = targets.isEmpty() ? null : document.getAnnotation(targets.getFirst());
        boolean visible = annotation != null && annotation.hasInfo();
        infoBox.setVisible(visible);
        infoBox.setManaged(visible);
        if (!visible) {
            return;
        }
        infoTitleLabel.setText(AnnotationService.nameOf(targets.getFirst()));
        CategoryViews.show(infoCategoryLabel, categoryOf(targets.getFirst()));
        infoTextLabel.setText(annotation.getInfo());
        String source = annotation.getInfoSource();
        infoSourceLink.setText(source == null ? "" : AppContext.sourceTitle(source));
        infoSourceLink.setVisible(source != null);
        infoSourceLink.setManaged(source != null);
        infoSourceLink.setVisited(false);
    }

    // -------------------------------------------------------------------------------------------------- groups

    /**
     * Applies the text filter of the group list and the category filter of the application.
     */
    private void applyFilter() {
        if (filteredGroups == null) {
            return;
        }
        String wanted = Formats.normalize(groupFilterField.getText()).strip();
        CategoryFilter filter = currentFilter();
        groupsFiltered.set(!wanted.isEmpty() || !filter.isAll());
        G selected = currentGroup;
        filteredGroups.setPredicate(groupsFiltered.get()
                ? group -> (wanted.isEmpty() || Formats.normalize(groupName(group)).contains(wanted))
                && groupPassesCategory(group, filter)
                : null);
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
        applyItemFilter();
    }

    /**
     * Shows only the items of the chosen category; all items when the group itself has that category.
     */
    private void applyItemFilter() {
        CategoryFilter filter = currentFilter();
        boolean filtering = itemsAnnotatable() && currentGroup != null && !filter.isAll()
                && !(filter.isCategory() && filter.matches(categoryId(currentGroup)));
        itemsFiltered.set(filtering);
        visibleItems.setPredicate(filtering ? item -> filter.matches(categoryId(item)) : null);
        updateGroupTitle();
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
        visibleItems = new FilteredList<>(items);
        itemTable.setItems(visibleItems);
        itemTable.getSelectionModel().clearSelection();
        itemTable.scrollTo(0);
        applyItemFilter();
        updateInfoBox();
    }

    private void updateGroupTitle() {
        if (currentGroup == null) {
            boolean empty = document == null || groupsOf(document).isEmpty();
            groupTitleLabel.setText(empty ? "Soubor je zatím prázdný" : "Není vybráno");
            groupSubtitleLabel.setText(empty || !groupsFiltered.get()
                    ? "Tlačítkem + vlevo založíte " + groupNoun().accusative() + "."
                    : "Zvolenému filtru nic neodpovídá.");
            itemTable.setPlaceholder(new Label(""));
        } else {
            groupTitleLabel.setText(groupName(currentGroup));
            groupSubtitleLabel.setText(itemsFiltered.get()
                    ? Formats.count(visibleItems.size()) + " z " + itemNoun().count(items.size()) + " (filtr kategorie)"
                    : itemNoun().count(items.size()));
            itemTable.setPlaceholder(new Label(itemsFiltered.get() && !items.isEmpty()
                    ? "Žádná položka této skupiny nemá zvolenou kategorii."
                    : "Zatím bez položek. Přidejte první tlačítkem +."));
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
        adoptNewRow(group);
        selectGroup(group);
        context.status("Přidáno: " + groupName(group));
    }

    /**
     * A row created in the editor receives what is already known about its name; when a category filter is
     * active and nothing is known, it gets the chosen category so that it stays visible.
     */
    private void adoptNewRow(Object row) {
        if (AnnotationService.nameOf(row) == null) {
            return;
        }
        context.annotations().inheritByName(document, List.of(row));
        CategoryFilter filter = currentFilter();
        if (filter.isCategory() && categoryId(row) == null) {
            Category category = context.annotations().findCategory(filter.categoryId());
            if (category != null) {
                context.annotations().setCategory(document, List.of(row), category);
            }
        }
    }

    @FXML
    protected void onRenameGroup() {
        if (currentGroup != null && promptRenameGroup(currentGroup)) {
            changed();
            // the stored reference carries the name of the row
            context.annotations().persist(document);
            updateGroupTitle();
            updateInfoBox();
        }
    }

    @FXML
    protected void onDuplicateGroup() {
        if (currentGroup == null) {
            return;
        }
        G source = currentGroup;
        G copy = copyGroup(source);
        ObservableList<G> groups = groupsOf(document);
        groups.add(identityIndex(groups, source) + 1, copy);
        groupsChanged();
        changed();
        copyAnnotations(source, copy);
        selectGroup(copy);
        context.status("Vytvořena kopie: " + groupName(copy));
    }

    private void copyAnnotations(G source, G copy) {
        copyAnnotation(source, copy);
        List<I> sourceItems = itemsOf(source);
        List<I> copiedItems = itemsOf(copy);
        for (int i = 0; i < Math.min(sourceItems.size(), copiedItems.size()); i++) {
            copyAnnotation(sourceItems.get(i), copiedItems.get(i));
        }
        context.annotations().persist(document);
        document.fireAnnotationsChanged();
    }

    private void copyAnnotation(Object source, Object copy) {
        Annotation annotation = document.getAnnotation(source);
        if (annotation != null && !annotation.isEmpty()) {
            document.setAnnotation(copy, annotation.copy());
        }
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
        if (group == null || groupsFiltered.get()) {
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

    /**
     * @return positions of the selected items in the group (not in the possibly filtered table), ascending.
     */
    private List<Integer> selectedRows() {
        List<Integer> selected = new ArrayList<>();
        for (Integer viewIndex : itemTable.getSelectionModel().getSelectedIndices()) {
            if (viewIndex != null && viewIndex >= 0 && viewIndex < visibleItems.size()) {
                selected.add(visibleItems.getSourceIndex(viewIndex));
            }
        }
        selected.sort(Comparator.naturalOrder());
        return selected;
    }

    /**
     * Selects the items at the given positions in the group, as far as the table shows them.
     */
    private void selectRows(List<Integer> rows) {
        itemTable.getSelectionModel().clearSelection();
        int first = -1;
        for (int row : rows) {
            int viewIndex = row >= 0 && row < items.size() ? visibleItems.getViewIndex(row) : -1;
            if (viewIndex >= 0) {
                itemTable.getSelectionModel().select(viewIndex);
                first = first < 0 ? viewIndex : first;
            }
        }
        if (first >= 0) {
            itemTable.scrollTo(Math.max(0, first - 3));
            itemTable.getFocusModel().focus(first);
        }
        updateInfoBox();
    }

    @FXML
    protected void onAddItem() {
        if (currentGroup == null) {
            return;
        }
        List<Integer> selected = selectedRows();
        I template = null;
        if (!selected.isEmpty()) {
            template = items.get(selected.getLast());
        } else if (!items.isEmpty()) {
            template = items.getLast();
        }
        I item = promptNewItem(currentGroup, template);
        if (item == null) {
            return;
        }
        int position = selected.isEmpty() ? items.size() : selected.getLast() + 1;
        items.add(position, item);
        itemsChanged(currentGroup);
        changed();
        adoptNewRow(item);
        selectRows(List.of(position));
    }

    @FXML
    protected void onEditItem() {
        List<Integer> selected = selectedRows();
        if (currentGroup == null || selected.size() != 1) {
            return;
        }
        int row = selected.getFirst();
        I original = items.get(row);
        I edited = promptEditItem(currentGroup, original);
        if (edited == null) {
            return;
        }
        items.set(row, edited);
        itemsChanged(currentGroup);
        changed();
        if (AnnotationService.nameOf(edited) != null) {
            context.annotations().transfer(document, original, edited);
            document.fireAnnotationsChanged();
        }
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
        int next = Math.min(selected.getFirst(), items.size() - 1);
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
        if (currentGroup == null || selected.isEmpty() || itemsFiltered.get()) {
            return;
        }
        int edge = direction < 0 ? selected.getFirst() : selected.getLast();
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
     * Row of the group list: number, colour of the category, name, mark of stored information and the
     * number of items.
     */
    private final class GroupCell extends ListCell<G> {

        private final Label number = new Label();
        private final Region category = CategoryViews.dot(null);
        private final Label name = new Label();
        private final FontIcon info = new FontIcon("mdi2i-information-outline");
        private final Label count = new Label();
        private final HBox box = new HBox(number, category, name, info, count);
        private final Tooltip tooltip = new Tooltip();

        GroupCell() {
            box.getStyleClass().add("group-cell");
            number.getStyleClass().add("group-number");
            number.setMinWidth(Region.USE_PREF_SIZE);
            info.setIconSize(15);
            info.getStyleClass().add("info-mark");
            count.getStyleClass().add("group-count");
            count.setMinWidth(Region.USE_PREF_SIZE);
            name.setMaxWidth(Double.MAX_VALUE);
            name.setTextOverrun(OverrunStyle.ELLIPSIS);
            HBox.setHgrow(name, Priority.ALWAYS);
            tooltip.setWrapText(true);
            tooltip.setMaxWidth(420);
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(G group, boolean empty) {
            super.updateItem(group, empty);
            if (empty || group == null) {
                setGraphic(null);
                setTooltip(null);
                return;
            }
            number.setText(groupNumber(group));
            Category groupCategory = categoryOf(group);
            CategoryViews.paint(category, groupCategory);
            name.setText(groupName(group));
            String text = infoOf(group);
            info.setVisible(text != null);
            info.setManaged(text != null);
            count.setText(Formats.count(itemsOf(group).size()));
            if (groupCategory != null || text != null) {
                tooltip.setText((groupCategory != null ? "Kategorie: " + groupCategory.name() : "")
                        + (groupCategory != null && text != null ? "\n" : "") + (text != null ? text : ""));
                setTooltip(tooltip);
            } else {
                setTooltip(null);
            }
            setGraphic(box);
        }
    }
}
