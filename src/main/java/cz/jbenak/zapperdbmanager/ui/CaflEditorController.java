package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.CaflDocument;
import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.service.CatalogConverter;
import cz.jbenak.zapperdbmanager.service.Formats;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.TableColumn;

import java.util.List;
import java.util.Optional;

/**
 * Controller of {@code cafl-editor.fxml}: editor of a file with programs divided into subprograms.
 * Programs and subprograms are renumbered automatically whenever their order changes.
 */
public class CaflEditorController extends GroupedEditorController<CaflDocument, Program, Subprogram> {

    private static final Noun GROUP = new Noun("program", "programy", "programů", "program");
    private static final Noun ITEM = new Noun("podprogram", "podprogramy", "podprogramů", "podprogram");

    @FXML
    private TableColumn<Subprogram, String> frequencyColumn;
    @FXML
    private TableColumn<Subprogram, String> durationColumn;
    @FXML
    private TableColumn<Subprogram, String> waveformColumn;
    @FXML
    private TableColumn<Subprogram, String> amplitudeColumn;
    @FXML
    private TableColumn<Subprogram, String> offsetColumn;
    @FXML
    private TableColumn<Subprogram, String> reservedColumn;

    @Override
    protected void configureColumns() {
        textColumn(frequencyColumn, Formats::frequency);
        textColumn(durationColumn, subprogram -> subprogram.getDurationMins() + " min");
        textColumn(waveformColumn, subprogram -> Integer.toString(subprogram.getWaveform()));
        textColumn(amplitudeColumn, subprogram -> Integer.toString(subprogram.getAmplitude()));
        textColumn(offsetColumn, subprogram -> Integer.toString(subprogram.getOffset()));
        textColumn(reservedColumn, subprogram -> Integer.toString(subprogram.getReserved()));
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
    protected ObservableList<Program> groupsOf(CaflDocument document) {
        return document.getPrograms();
    }

    @Override
    protected List<Subprogram> itemsOf(Program program) {
        return program.getSubprograms();
    }

    @Override
    protected String groupName(Program program) {
        return program.getName();
    }

    @Override
    protected String groupNumber(Program program) {
        // the number of the program is stored in the file
        return Long.toString(program.getNumber());
    }

    @Override
    protected boolean itemsAnnotatable() {
        // subprograms have no name; category and information belong to the program
        return false;
    }

    @Override
    protected int rowNumber(int index) {
        return index;
    }

    @Override
    protected void groupsChanged() {
        document().renumberPrograms();
    }

    @Override
    protected void itemsChanged(Program program) {
        CaflDocument.renumberSubprograms(program);
    }

    @Override
    protected Program promptNewGroup() {
        Optional<String> name = Dialogs.promptName(context().window(), "Nový program",
                "Program se skládá z podprogramů, které se spouštějí postupně. Číslo dostane automaticky.",
                "Název programu", "", "Vytvořit", Validators::programName);
        if (name.isEmpty()) {
            return null;
        }
        Program program = new Program();
        program.setName(name.get());
        return program;
    }

    @Override
    protected boolean promptRenameGroup(Program program) {
        Optional<String> name = Dialogs.promptName(context().window(), "Přejmenovat program", null, "Název programu",
                program.getName(), "Přejmenovat", Validators::programName);
        if (name.isEmpty() || name.get().equals(program.getName())) {
            return false;
        }
        program.setName(name.get());
        return true;
    }

    @Override
    protected Program copyGroup(Program program) {
        Program copy = CatalogConverter.copyOf(program);
        copy.setName(program.getName() + " kopie");
        return copy;
    }

    @Override
    protected Subprogram promptNewItem(Program program, Subprogram template) {
        SubprogramDialogController dialog = Dialogs.open(context().window(), "subprogram-dialog.fxml",
                (SubprogramDialogController controller) -> controller.configure("Nový podprogram",
                        "Program " + program.getName(), "Přidat", template));
        return dialog.getResult();
    }

    @Override
    protected Subprogram promptEditItem(Program program, Subprogram item) {
        SubprogramDialogController dialog = Dialogs.open(context().window(), "subprogram-dialog.fxml",
                (SubprogramDialogController controller) -> controller.configure("Upravit podprogram",
                        "Program " + program.getName(), "Uložit", item));
        return dialog.getResult();
    }

    @Override
    protected Group toCatalogBlock(Program program, List<Subprogram> items) {
        return CatalogConverter.toGroup(program, items);
    }
}
