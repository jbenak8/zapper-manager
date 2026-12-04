package cz.jbenak.zapperdbmanager.store;

/**
 * Stored category and looked-up information of one named row of a frequency file.
 *
 * @param fileName   name of the frequency file the row belongs to
 * @param lineNumber line of the row in that file, counted from 1; values below 1 mark rows which were removed
 *                   in an unsaved editing session and are matched by name only
 * @param name       name written on the row (group, pathogen or program name)
 * @param categoryId category of the row or {@code null}
 * @param info       looked-up information or {@code null}
 * @param infoSource where the information comes from (e.g. the address of an encyclopedia article) or {@code null}
 * @param updatedAt  time of the last change in ISO-8601 format
 */
public record AnnotationRow(String fileName, int lineNumber, String name, Long categoryId, String info,
                            String infoSource, String updatedAt) {
}
