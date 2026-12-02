package cz.jbenak.zapperdbmanager.model.cafl;

import java.util.ArrayList;
import java.util.List;

@lombok.Data
public class Program {

    private long number;
    private String name;
    private List<Subprogram> subprograms = new ArrayList<>();

    /**
     * Generates the program header line formatted for file output.
     * @return comma-separated line {@code number,name,subprogramCount}, e.g. {@code 0,Abscesy,11}.
     */
    public String toFileFormattedString() {
        return number + "," + (name != null ? name : "") + "," + (subprograms != null ? subprograms.size() : 0);
    }
}
