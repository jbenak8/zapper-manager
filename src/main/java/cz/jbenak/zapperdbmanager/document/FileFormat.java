package cz.jbenak.zapperdbmanager.document;

/**
 * Supported text file formats.
 */
public enum FileFormat {

    /** Tab-separated groups of pathogens: {@code [Group]} headers followed by pathogen lines, closed by {@code [STOP]}. */
    ETDFL("Skupiny patogenů"),

    /** Comma-separated programs: {@code number,name,count} headers followed by {@code #,...} subprogram lines. */
    CAFL("Programy a podprogramy");

    private final String label;

    FileFormat(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
