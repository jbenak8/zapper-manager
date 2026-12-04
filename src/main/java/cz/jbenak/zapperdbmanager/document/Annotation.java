package cz.jbenak.zapperdbmanager.document;

/**
 * What the program knows about one named row beyond the content of the file: its category and looked-up
 * information. Annotations are never written to the frequency files, they are kept in the program database.
 */
public final class Annotation {

    private Long categoryId;
    private String info;
    private String infoSource;
    private String updatedAt;

    public Annotation() {
    }

    public Annotation(Long categoryId, String info, String infoSource) {
        this.categoryId = categoryId;
        this.info = info;
        this.infoSource = infoSource;
    }

    /** @return identifier of the category or {@code null}. */
    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    /** @return looked-up information or {@code null}. */
    public String getInfo() {
        return info;
    }

    public void setInfo(String info) {
        this.info = info == null || info.isBlank() ? null : info.strip();
    }

    /** @return where the information comes from or {@code null}. */
    public String getInfoSource() {
        return infoSource;
    }

    public void setInfoSource(String infoSource) {
        this.infoSource = infoSource == null || infoSource.isBlank() ? null : infoSource.strip();
    }

    /** @return time of the last change in ISO-8601 format or {@code null} when it was never stored. */
    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    public boolean hasInfo() {
        return info != null;
    }

    /** @return true when there is nothing worth storing. */
    public boolean isEmpty() {
        return categoryId == null && info == null;
    }

    public Annotation copy() {
        Annotation copy = new Annotation(categoryId, info, infoSource);
        copy.updatedAt = updatedAt;
        return copy;
    }
}
