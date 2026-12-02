package cz.jbenak.zapperdbmanager.document;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes documents as plain text files. Lines are produced by the {@code toFileFormattedString}
 * methods of the model and are separated by CR+LF as in the original device files.
 */
public final class DocumentWriter {

    public static final String LINE_SEPARATOR = "\r\n";

    private DocumentWriter() {
    }

    public static byte[] toBytes(FrequencyDocument document) {
        StringBuilder content = new StringBuilder();
        for (String line : document.toLines()) {
            content.append(line).append(LINE_SEPARATOR);
        }
        if (!document.getCharset().newEncoder().canEncode(content)) {
            // e.g. a name with characters unknown to the original code page of the file: never lose them
            document.setCharset(StandardCharsets.UTF_8);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (document.isByteOrderMark()) {
            out.write(0xEF);
            out.write(0xBB);
            out.write(0xBF);
        }
        out.writeBytes(content.toString().getBytes(document.getCharset()));
        return out.toByteArray();
    }

    public static void write(FrequencyDocument document, Path target) throws IOException {
        Files.write(target, toBytes(document));
    }
}
