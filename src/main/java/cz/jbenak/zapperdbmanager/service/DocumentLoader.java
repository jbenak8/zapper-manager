package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.document.DocumentReader;
import cz.jbenak.zapperdbmanager.document.FrequencyDocument;
import cz.jbenak.zapperdbmanager.document.UnsupportedFormatException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Loads single files and whole folders.
 */
public final class DocumentLoader {

    /**
     * @param documents successfully loaded documents
     * @param skipped   number of files of a folder which were skipped because they are not frequency files
     * @param errors    files which could not be loaded together with the reason
     */
    public record LoadResult(List<FrequencyDocument> documents, int skipped, Map<Path, String> errors) {
    }

    private DocumentLoader() {
    }

    /**
     * Loads the given files; folders are expanded to the files they directly contain.
     * Unrecognised files inside of folders are skipped silently, unrecognised explicitly chosen files are errors.
     */
    public static LoadResult load(List<Path> paths) {
        Loading loading = new Loading();
        for (Path path : paths) {
            if (Files.isDirectory(path)) {
                loading.readFolder(path);
            } else {
                loading.readFile(path, false);
            }
        }
        return new LoadResult(loading.documents, loading.skipped, loading.errors);
    }

    /**
     * Collects the outcome of one {@link #load} call.
     */
    private static final class Loading {

        private final List<FrequencyDocument> documents = new ArrayList<>();
        private final Map<Path, String> errors = new LinkedHashMap<>();
        private int skipped;

        private void readFolder(Path folder) {
            List<Path> files;
            try {
                files = listFiles(folder);
            } catch (IOException e) {
                errors.put(folder, "Složku se nepodařilo přečíst: " + describe(e));
                return;
            }
            for (Path file : files) {
                readFile(file, true);
            }
        }

        /**
         * @param skipUnrecognised true for files found in a folder: a file of another format is only counted,
         *                         false for files chosen explicitly: then it is reported as an error
         */
        private void readFile(Path file, boolean skipUnrecognised) {
            try {
                documents.add(DocumentReader.read(file));
            } catch (UnsupportedFormatException e) {
                if (skipUnrecognised) {
                    skipped++;
                } else {
                    errors.put(file, describe(e));
                }
            } catch (IOException | RuntimeException e) {
                errors.put(file, describe(e));
            }
        }

        private static List<Path> listFiles(Path folder) throws IOException {
            try (Stream<Path> stream = Files.list(folder)) {
                return stream
                        .filter(Files::isRegularFile)
                        .sorted(Comparator.comparing(file -> file.getFileName().toString(),
                                String.CASE_INSENSITIVE_ORDER))
                        .toList();
            }
        }

        private static String describe(Exception e) {
            if (e instanceof UnsupportedFormatException) {
                return e.getMessage();
            }
            String message = e.getMessage();
            return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
        }
    }
}
