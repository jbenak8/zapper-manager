package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.model.etdfl.Unit;
import cz.jbenak.zapperdbmanager.service.CatalogConverter;
import cz.jbenak.zapperdbmanager.service.Formats;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;

import java.util.List;
import java.util.Optional;

/**
 * Controller of {@code etdfl-editor.fxml}: editor of a file with groups of pathogens, i.e. also of a catalog.
 */
public class EtdflEditorController extends GroupedEditorController<EtdflDocument, Group, Pathogen> {

    private static final Noun GROUP = new Noun("skupina", "skupiny", "skupin", "skupinu");
    private static final Noun ITEM = new Noun("položka", "položky", "položek", "položku");

    @FXML
    private Label catalogChip;
    @FXML
    private TableColumn<Pathogen, String> nameColumn;
    @FXML
    private TableColumn<Pathogen, String> frequencyColumn;
    @FXML
    private TableColumn<Pathogen, String> stepColumn;
    @FXML
    private TableColumn<Pathogen, String> durationColumn;

    @Override
    void init(AppContext context) {
        super.init(context);
        context.workspace().targetCatalogProperty().addListener((observable, oldValue, newValue) ->
                updateHeaderExtras());
        updateHeaderExtras();
    }

    @Override
    protected void configureColumns() {
        textColumn(nameColumn, Pathogen::getName);
        textColumn(frequencyColumn, Formats::frequency);
        textColumn(stepColumn, Formats::step);
        textColumn(durationColumn, Formats::duration);
    }

    @Override
    protected void updateHeaderExtras() {
        boolean target = context() != null && document() != null
                && context().workspace().getTargetCatalog() == document();
        catalogChip.setVisible(target);
        catalogChip.setManaged(target);
    }

    @Override
    protected Noun groupNoun() {
        return GROUP;
    }

    @Override
    protected Noun itemNoun() {
        return ITEM;
    }

    @Override
    protected ObservableList<Group> groupsOf(EtdflDocument document) {
        return document.getGroups();
    }

    @Override
    protected List<Pathogen> itemsOf(Group group) {
        return group.getPathogens();
    }

    @Override
    protected String groupName(Group group) {
        return group.getName();
    }

    @Override
    protected String groupPrefix(Group group) {
        // groups of pathogens have no number in the file
        return null;
    }

    @Override
    protected int rowNumber(int index) {
        return index + 1;
    }

    @Override
    protected Group promptNewGroup() {
        Optional<String> name = Dialogs.promptName(context().window(), "Nová skupina",
                "Skupina sdružuje patogeny, které se spouštějí společně.", "Název skupiny", "", "Vytvořit",
                Validators::groupName);
        if (name.isEmpty()) {
            return null;
        }
        Group group = new Group();
        group.setName(name.get());
        return group;
    }

    @Override
    protected boolean promptRenameGroup(Group group) {
        Optional<String> name = Dialogs.promptName(context().window(), "Přejmenovat skupinu", null, "Název skupiny",
                group.getName(), "Přejmenovat", Validators::groupName);
        if (name.isEmpty() || name.get().equals(group.getName())) {
            return false;
        }
        group.setName(name.get());
        return true;
    }

    @Override
    protected Group copyGroup(Group group) {
        Group copy = CatalogConverter.copyOf(group);
        copy.setName(group.getName() + " kopie");
        return copy;
    }

    @Override
    protected Pathogen promptNewItem(Group group, Pathogen template) {
        Pathogen source = template;
        if (source == null) {
            // first item of a group: offer the group name and a constant frequency in kHz for three minutes
            source = new Pathogen();
            source.setName(group.getName());
            source.setFrequencyUnit(Unit.KHZ);
            source.setDurationMins(3);
        }
        Pathogen prefilled = source;
        PathogenDialogController dialog = Dialogs.open(context().window(), "pathogen-dialog.fxml",
                (PathogenDialogController controller) -> controller.configure("Nová položka",
                        "Skupina " + group.getName(), "Přidat", prefilled));
        return dialog.getResult();
    }

    @Override
    protected Pathogen promptEditItem(Group group, Pathogen item) {
        PathogenDialogController dialog = Dialogs.open(context().window(), "pathogen-dialog.fxml",
                (PathogenDialogController controller) -> controller.configure("Upravit položku",
                        "Skupina " + group.getName(), "Uložit", item));
        return dialog.getResult();
    }

    @Override
    protected Group toCatalogBlock(Group group, List<Pathogen> items) {
        return CatalogConverter.groupOf(group.getName(), items);
    }
}
