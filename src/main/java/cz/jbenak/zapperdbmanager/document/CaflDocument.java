package cz.jbenak.zapperdbmanager.document;

import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.ArrayList;
import java.util.List;

/**
 * File with programs divided into subprograms.
 */
public final class CaflDocument extends FrequencyDocument {

    private final ObservableList<Program> programs = FXCollections.observableArrayList();

    public ObservableList<Program> getPrograms() {
        return programs;
    }

    /**
     * Numbers the programs from zero in their current order.
     */
    public void renumberPrograms() {
        for (int i = 0; i < programs.size(); i++) {
            programs.get(i).setNumber(i);
        }
    }

    /**
     * Numbers the subprograms of the given program from zero in their current order.
     */
    public static void renumberSubprograms(Program program) {
        List<Subprogram> subprograms = program.getSubprograms();
        for (int i = 0; i < subprograms.size(); i++) {
            subprograms.get(i).setSequence(i);
        }
    }

    @Override
    public FileFormat getFormat() {
        return FileFormat.CAFL;
    }

    @Override
    public int getGroupCount() {
        return programs.size();
    }

    @Override
    public int getItemCount() {
        int count = 0;
        for (Program program : programs) {
            count += program.getSubprograms().size();
        }
        return count;
    }

    @Override
    public void forEachNamedElement(NamedElementVisitor visitor) {
        int line = 1;
        for (Program program : programs) {
            visitor.visit(program, program.getName(), line, true);
            // subprograms have no name, they only take lines
            line += 1 + program.getSubprograms().size();
        }
    }

    @Override
    public List<String> toLines() {
        List<String> lines = new ArrayList<>();
        for (Program program : programs) {
            lines.add(program.toFileFormattedString());
            for (Subprogram subprogram : program.getSubprograms()) {
                lines.add(subprogram.toFileFormattedString());
            }
        }
        return lines;
    }
}
