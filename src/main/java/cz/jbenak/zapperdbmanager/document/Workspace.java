package cz.jbenak.zapperdbmanager.document;

import javafx.beans.Observable;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * All documents currently opened in the application.
 */
public final class Workspace {

    private final ObservableList<FrequencyDocument> documents = FXCollections.observableArrayList(
            document -> new Observable[]{document.dirtyProperty(), document.revisionProperty(), document.nameProperty()});
    private final ObjectProperty<EtdflDocument> targetCatalog = new SimpleObjectProperty<>(this, "targetCatalog");

    /**
     * @return opened documents; the list also fires update events when a document is modified, saved or renamed.
     */
    public ObservableList<FrequencyDocument> getDocuments() {
        return documents;
    }

    /**
     * @return catalog into which groups and pathogens are taken over by default.
     */
    public EtdflDocument getTargetCatalog() {
        return targetCatalog.get();
    }

    public void setTargetCatalog(EtdflDocument catalog) {
        targetCatalog.set(catalog);
    }

    public ObjectProperty<EtdflDocument> targetCatalogProperty() {
        return targetCatalog;
    }

    /**
     * @return documents which can be used as a catalog, i.e. all files with groups of pathogens.
     */
    public List<EtdflDocument> getCatalogs() {
        List<EtdflDocument> catalogs = new ArrayList<>();
        for (FrequencyDocument document : documents) {
            if (document instanceof EtdflDocument etdfl) {
                catalogs.add(etdfl);
            }
        }
        return catalogs;
    }

    public Optional<FrequencyDocument> findByPath(Path file) {
        Path wanted = file.toAbsolutePath().normalize();
        for (FrequencyDocument document : documents) {
            if (document.getPath() != null && document.getPath().toAbsolutePath().normalize().equals(wanted)) {
                return Optional.of(document);
            }
        }
        return Optional.empty();
    }

    /**
     * Creates a new empty catalog which is not stored in any file yet.
     */
    public EtdflDocument createCatalog(String name) {
        EtdflDocument catalog = new EtdflDocument();
        catalog.setName(uniqueName(name));
        catalog.touch();
        documents.add(0, catalog);
        setTargetCatalog(catalog);
        return catalog;
    }

    public void close(FrequencyDocument document) {
        documents.remove(indexOf(document));
        if (getTargetCatalog() == document) {
            setTargetCatalog(null);
        }
    }

    public int indexOf(FrequencyDocument document) {
        for (int i = 0; i < documents.size(); i++) {
            if (documents.get(i) == document) {
                return i;
            }
        }
        return -1;
    }

    public boolean hasUnsavedChanges() {
        for (FrequencyDocument document : documents) {
            if (document.isDirty()) {
                return true;
            }
        }
        return false;
    }

    private String uniqueName(String name) {
        String base = name;
        String extension = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            extension = name.substring(dot);
        }
        String candidate = name;
        int counter = 2;
        while (isNameUsed(candidate)) {
            candidate = base + " " + counter++ + extension;
        }
        return candidate;
    }

    private boolean isNameUsed(String name) {
        for (FrequencyDocument document : documents) {
            if (name.equalsIgnoreCase(document.getName())) {
                return true;
            }
        }
        return false;
    }
}
