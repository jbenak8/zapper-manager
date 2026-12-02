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
        List<FrequencyDocument> documents = new ArrayList<>();
        Map<Path, String> errors = new LinkedHashMap<>();
        int skipped = 0;
        for (Path path : paths) {
            if (Files.isDirectory(path)) {
                List<Path> files;
                try {
                    files = listFiles(path);
                } catch (IOException e) {
                    errors.put(path, "Složku se nepodařilo přečíst: " + describe(e));
                    continue;
                }
                for (Path file : files) {
                    try {
                        documents.add(DocumentReader.read(file));
                    } catch (UnsupportedFormatException e) {
                        skipped++;
                    } catch (IOException | RuntimeException e) {
                        errors.put(file, describe(e));
                    }
                }
            } else {
                try {
                    documents.add(DocumentReader.read(path));
                } catch (IOException | RuntimeException e) {
                    errors.put(path, describe(e));
                }
            }
        }
        return new LoadResult(documents, skipped, errors);
    }

    private static List<Path> listFiles(Path folder) throws IOException {
        try (Stream<Path> stream = Files.list(folder)) {
            return stream
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(file -> file.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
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
