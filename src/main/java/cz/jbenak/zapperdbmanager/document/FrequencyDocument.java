package cz.jbenak.zapperdbmanager.document;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * One opened (or newly created) file together with its editing state.
 */
public abstract sealed class FrequencyDocument permits EtdflDocument, CaflDocument {

    private final ObjectProperty<Path> path = new SimpleObjectProperty<>(this, "path");
    private final StringProperty name = new SimpleStringProperty(this, "name", "");
    private final BooleanProperty dirty = new SimpleBooleanProperty(this, "dirty");
    private final IntegerProperty revision = new SimpleIntegerProperty(this, "revision");
    private final List<String> warnings = new ArrayList<>();
    private Charset charset = StandardCharsets.UTF_8;
    private boolean byteOrderMark;

    public abstract FileFormat getFormat();

    /** @return number of groups (ETDFL) or programs (CAFL). */
    public abstract int getGroupCount();

    /** @return number of pathogens (ETDFL) or subprograms (CAFL) in the whole file. */
    public abstract int getItemCount();

    /** @return file content, one element per line, produced by the {@code toFileFormattedString} methods of the model. */
    public abstract List<String> toLines();

    /**
     * Marks the document as modified and notifies listeners that its content changed.
     */
    public void touch() {
        dirty.set(true);
        revision.set(revision.get() + 1);
    }

    /**
     * Called after the document has been written to the given file.
     */
    public void markSaved(Path file) {
        setPath(file);
        dirty.set(false);
        revision.set(revision.get() + 1);
    }

    public Path getPath() {
        return path.get();
    }

    public void setPath(Path file) {
        path.set(file);
        if (file != null && file.getFileName() != null) {
            name.set(file.getFileName().toString());
        }
    }

    public ObjectProperty<Path> pathProperty() {
        return path;
    }

    public String getName() {
        return name.get();
    }

    public void setName(String value) {
        name.set(value);
    }

    public StringProperty nameProperty() {
        return name;
    }

    public boolean isDirty() {
        return dirty.get();
    }

    public BooleanProperty dirtyProperty() {
        return dirty;
    }

    public IntegerProperty revisionProperty() {
        return revision;
    }

    /** @return problems found while reading the file (human readable, one per entry). */
    public List<String> getWarnings() {
        return warnings;
    }

    public Charset getCharset() {
        return charset;
    }

    public void setCharset(Charset charset) {
        this.charset = charset;
    }

    public boolean isByteOrderMark() {
        return byteOrderMark;
    }

    public void setByteOrderMark(boolean byteOrderMark) {
        this.byteOrderMark = byteOrderMark;
    }

    @Override
    public String toString() {
        return getName();
    }
}
