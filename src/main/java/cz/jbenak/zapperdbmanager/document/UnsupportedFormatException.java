package cz.jbenak.zapperdbmanager.document;

import java.io.IOException;

/**
 * Thrown when a file is not recognised as one of the supported {@link FileFormat}s.
 */
public class UnsupportedFormatException extends IOException {

    public UnsupportedFormatException(String message) {
        super(message);
    }
}
