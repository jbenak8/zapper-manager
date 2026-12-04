package cz.jbenak.zapperdbmanager.document;

import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.ArrayList;
import java.util.List;

/**
 * File with groups of pathogens ({@code Group<Pathogen>}). This is also the format of user catalogs.
 */
public final class EtdflDocument extends FrequencyDocument {

    /** Name of the pseudo group closing the file: {@code [STOP]}. */
    public static final String STOP_MARK = "STOP";

    private final ObservableList<Group> groups = FXCollections.observableArrayList();

    public ObservableList<Group> getGroups() {
        return groups;
    }

    @Override
    public FileFormat getFormat() {
        return FileFormat.ETDFL;
    }

    @Override
    public int getGroupCount() {
        return groups.size();
    }

    @Override
    public int getItemCount() {
        int count = 0;
        for (Group group : groups) {
            count += group.getPathogens().size();
        }
        return count;
    }

    @Override
    public void forEachNamedElement(NamedElementVisitor visitor) {
        int line = 1;
        for (Group group : groups) {
            visitor.visit(group, group.getName(), line++, true);
            for (Pathogen pathogen : group.getPathogens()) {
                visitor.visit(pathogen, pathogen.getName(), line++, false);
            }
        }
    }

    @Override
    public List<String> toLines() {
        List<String> lines = new ArrayList<>();
        for (Group group : groups) {
            lines.add(group.toFileFormattedString());
            for (Pathogen pathogen : group.getPathogens()) {
                lines.add(pathogen.toFileFormattedString());
            }
        }
        lines.add("[" + STOP_MARK + "]");
        return lines;
    }
}
