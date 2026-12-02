package cz.jbenak.zapperdbmanager.model.etdfl;

import java.util.ArrayList;
import java.util.List;

@lombok.Data
public class Group {

    private String name;
    private List<Pathogen> pathogens = new ArrayList<>();

    /**
     * Generates the group header line formatted for file output.
     * @return group name enclosed in square brackets, e.g. {@code [Herpesvirus]}.
     */
    public String toFileFormattedString() {
        return "[" + (name != null ? name : "") + "]";
    }
}
