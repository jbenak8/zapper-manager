package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.service.Formats;

import java.math.BigDecimal;

/**
 * Validation of the values entered in forms. Methods returning {@code String} give an error message for an
 * unacceptable value and {@code null} for a valid one.
 */
final class Validators {

    private static final BigDecimal MAX_FREQUENCY = new BigDecimal("1000000000");

    private Validators() {
    }

    static String groupName(String value) {
        if (value == null || value.isBlank()) {
            return "Zadejte název skupiny.";
        }
        if (containsAny(value, "\t\r\n")) {
            return "Název nesmí obsahovat tabulátor ani konec řádku.";
        }
        if (EtdflDocument.STOP_MARK.equalsIgnoreCase(value.strip())) {
            return "Název „STOP“ je vyhrazen pro ukončení souboru.";
        }
        return null;
    }

    static String pathogenName(String value) {
        if (value == null || value.isBlank()) {
            return "Zadejte název položky.";
        }
        if (containsAny(value, "\t\r\n")) {
            return "Název nesmí obsahovat tabulátor ani konec řádku.";
        }
        return null;
    }

    static String programName(String value) {
        if (value == null || value.isBlank()) {
            return "Zadejte název programu.";
        }
        if (containsAny(value, ",\t\r\n")) {
            return "Název nesmí obsahovat čárku, tabulátor ani konec řádku.";
        }
        if (value.strip().startsWith("#")) {
            return "Název nesmí začínat znakem #.";
        }
        return null;
    }

    static String fileName(String value) {
        if (value == null || value.isBlank()) {
            return "Zadejte název katalogu.";
        }
        if (containsAny(value, "\\/:*?\"<>|\t\r\n")) {
            return "Název nesmí obsahovat znaky \\ / : * ? \" < > |";
        }
        return null;
    }

    /**
     * @return hint for names with diacritics, {@code null} for plain ASCII names.
     */
    static String asciiHint(String value) {
        if (Formats.hasNonAscii(value)) {
            return "Název obsahuje diakritiku nebo jiné zvláštní znaky. Původní soubory je nepoužívají, "
                    + "přístroj je nemusí zobrazit správně.";
        }
        return null;
    }

    /**
     * Parses a non-negative decimal number with at most three decimals; both decimal point and comma are accepted.
     *
     * @param what name of the value used in error messages, e.g. "Frekvence"
     * @throws IllegalArgumentException with a message for the user when the text is not acceptable
     */
    static BigDecimal decimal(String text, String what) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException(what + ": zadejte hodnotu.");
        }
        BigDecimal value;
        try {
            value = new BigDecimal(text.strip().replace(',', '.').replace(" ", ""));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(what + ": „" + text.strip() + "“ není číslo.");
        }
        if (value.signum() < 0) {
            throw new IllegalArgumentException(what + ": hodnota nesmí být záporná.");
        }
        if (value.compareTo(MAX_FREQUENCY) >= 0) {
            throw new IllegalArgumentException(what + ": hodnota je příliš velká.");
        }
        if (value.signum() != 0 && value.stripTrailingZeros().scale() > 3) {
            throw new IllegalArgumentException(what + ": nejvýše tři desetinná místa.");
        }
        return value;
    }

    /**
     * Parses a non-negative whole number; an empty text means zero.
     *
     * @throws IllegalArgumentException with a message for the user when the text is not acceptable
     */
    static int wholeNumber(String text, String what) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        int value;
        try {
            value = Integer.parseInt(text.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(what + ": „" + text.strip() + "“ není celé číslo.");
        }
        if (value < 0) {
            throw new IllegalArgumentException(what + ": hodnota nesmí být záporná.");
        }
        return value;
    }

    private static boolean containsAny(String value, String characters) {
        for (int i = 0; i < characters.length(); i++) {
            if (value.indexOf(characters.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }
}
