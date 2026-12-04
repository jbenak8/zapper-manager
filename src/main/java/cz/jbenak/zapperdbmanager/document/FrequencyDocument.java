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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * One opened (or newly created) file together with its editing state.
 */
public abstract sealed class FrequencyDocument permits EtdflDocument, CaflDocument {

    private final ObjectProperty<Path> path = new SimpleObjectProperty<>(this, "path");
    private final StringProperty name = new SimpleStringProperty(this, "name", "");
    private final BooleanProperty dirty = new SimpleBooleanProperty(this, "dirty");
    private final IntegerProperty revision = new SimpleIntegerProperty(this, "revision");
    private final List<String> warnings = new ArrayList<>();
    /** Categories and information of the named rows, keyed by the row object itself (not by its value). */
    private final Map<Object, Annotation> annotations = new IdentityHashMap<>();
    private Charset charset = StandardCharsets.UTF_8;
    private boolean byteOrderMark;

    /**
     * Receives the rows which carry a name: group headers, pathogens and programs.
     */
    @FunctionalInterface
    public interface NamedElementVisitor {

        /**
         * @param element    the {@code Group}, {@code Pathogen} or {@code Program}
         * @param name       its name
         * @param lineNumber line of the row in the file as it would be written now, counted from 1
         * @param group      true for a group header or a program, false for a pathogen inside of a group
         */
        void visit(Object element, String name, int lineNumber, boolean group);
    }

    public abstract FileFormat getFormat();

    /**
     * Walks through all named rows in the order of the file.
     */
    public abstract void forEachNamedElement(NamedElementVisitor visitor);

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
     * Notifies listeners that the content shown to the user changed without modifying the file
     * (categories and information live outside of the file).
     */
    public void fireAnnotationsChanged() {
        revision.set(revision.get() + 1);
    }

    /**
     * @return annotation of the given row or {@code null} when it has none.
     */
    public Annotation getAnnotation(Object element) {
        return annotations.get(element);
    }

    /**
     * @return annotation of the given row, created when missing.
     */
    public Annotation annotate(Object element) {
        return annotations.computeIfAbsent(element, key -> new Annotation());
    }

    public void setAnnotation(Object element, Annotation annotation) {
        if (annotation == null) {
            annotations.remove(element);
        } else {
            annotations.put(element, annotation);
        }
    }

    /**
     * @return all annotations keyed by the row object; rows removed from the document may still be present.
     */
    public Map<Object, Annotation> getAnnotations() {
        return annotations;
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
