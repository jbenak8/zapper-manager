package cz.jbenak.zapperdbmanager.document;

import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.model.etdfl.Unit;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Reads the supported text files. The format is recognised from the content, not from the file extension.
 * Lines which cannot be understood are reported in {@link FrequencyDocument#getWarnings()}.
 */
public final class DocumentReader {

    /** Larger files are certainly not frequency lists. */
    public static final long MAX_FILE_SIZE = 16L * 1024 * 1024;

    private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n|\\n|\\r");
    private static final Pattern CAFL_PROGRAM_LINE = Pattern.compile("^\\d+\\s*,.*,\\s*\\d+$");
    private static final int ETDFL_COLUMNS = 8;
    private static final int CAFL_COLUMNS = 9;

    private DocumentReader() {
    }

    public static FrequencyDocument read(Path file) throws IOException {
        if (Files.size(file) > MAX_FILE_SIZE) {
            throw new UnsupportedFormatException("Soubor je příliš velký.");
        }
        FrequencyDocument document = parse(Files.readAllBytes(file));
        document.setPath(file);
        return document;
    }

    public static FrequencyDocument parse(byte[] bytes) throws UnsupportedFormatException {
        for (byte b : bytes) {
            if (b == 0) {
                throw new UnsupportedFormatException("Soubor není textový.");
            }
        }
        Decoded decoded = decode(bytes);
        List<String> lines = List.of(LINE_BREAK.split(decoded.text(), -1));
        FileFormat format = detect(lines)
                .orElseThrow(() -> new UnsupportedFormatException("Soubor nemá žádný z podporovaných formátů."));
        FrequencyDocument document = switch (format) {
            case ETDFL -> parseEtdfl(lines);
            case CAFL -> parseCafl(lines);
        };
        document.setCharset(decoded.charset());
        document.setByteOrderMark(decoded.byteOrderMark());
        return document;
    }

    /**
     * Recognises the format from the first non-empty line.
     */
    public static Optional<FileFormat> detect(List<String> lines) {
        for (String line : lines) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (isGroupHeader(line) || line.split("\t", -1).length == ETDFL_COLUMNS) {
                return Optional.of(FileFormat.ETDFL);
            }
            if (CAFL_PROGRAM_LINE.matcher(trimmed).matches()) {
                return Optional.of(FileFormat.CAFL);
            }
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static boolean isGroupHeader(String line) {
        String trimmed = line.strip();
        return trimmed.length() >= 2 && trimmed.startsWith("[") && trimmed.endsWith("]") && line.indexOf('\t') < 0;
    }

    private static void warn(FrequencyDocument document, int lineNumber, String message) {
        document.getWarnings().add("Řádek " + lineNumber + ": " + message);
    }

    // ------------------------------------------------------------------------------------------------ decoding

    private record Decoded(String text, Charset charset, boolean byteOrderMark) {
    }

    private static Decoded decode(byte[] bytes) {
        boolean bom = bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF;
        int offset = bom ? 3 : 0;
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                    .toString();
            return new Decoded(text, StandardCharsets.UTF_8, bom);
        } catch (CharacterCodingException e) {
            // not UTF-8, most probably a file saved in the Central European Windows code page
            Charset fallback = Charset.isSupported("windows-1250")
                    ? Charset.forName("windows-1250") : StandardCharsets.ISO_8859_1;
            return new Decoded(new String(bytes, fallback), fallback, false);
        }
    }

    // --------------------------------------------------------------------------------------------------- ETDFL

    private static EtdflDocument parseEtdfl(List<String> lines) throws UnsupportedFormatException {
        EtdflParser parser = new EtdflParser();
        for (int i = 0; i < lines.size() && !parser.finished; i++) {
            if (!lines.get(i).isBlank()) {
                parser.accept(lines.get(i), i + 1);
            }
        }
        return parser.finish();
    }

    /**
     * State of reading a file with groups of pathogens line by line.
     */
    private static final class EtdflParser {

        private final EtdflDocument document = new EtdflDocument();
        private Group current;
        private boolean stopped;
        /** Set when content was found after the [STOP] mark; nothing more is read then. */
        private boolean finished;
        private int valid;
        private int invalid;

        private void accept(String line, int lineNumber) {
            if (stopped) {
                warn(document, lineNumber, "obsah za značkou [STOP] byl ignorován");
                finished = true;
            } else if (isGroupHeader(line)) {
                acceptHeader(line);
            } else {
                acceptPathogen(line, lineNumber);
            }
        }

        private void acceptHeader(String line) {
            String trimmed = line.strip();
            String name = trimmed.substring(1, trimmed.length() - 1);
            if (EtdflDocument.STOP_MARK.equalsIgnoreCase(name.strip())) {
                stopped = true;
            } else {
                startGroup(name);
            }
        }

        private void acceptPathogen(String line, int lineNumber) {
            try {
                Pathogen pathogen = parsePathogen(line);
                if (current == null) {
                    startGroup(pathogen.getName());
                    warn(document, lineNumber, "položka před první skupinou – byla vytvořena skupina „"
                            + pathogen.getName() + "“");
                }
                current.getPathogens().add(pathogen);
                valid++;
            } catch (IllegalArgumentException e) {
                invalid++;
                warn(document, lineNumber, e.getMessage() + " – řádek byl přeskočen");
            }
        }

        private void startGroup(String name) {
            current = new Group();
            current.setName(name);
            document.getGroups().add(current);
        }

        private EtdflDocument finish() throws UnsupportedFormatException {
            if (valid == 0 && invalid > 0) {
                throw new UnsupportedFormatException("Soubor neobsahuje žádné čitelné položky.");
            }
            if (!stopped) {
                document.getWarnings().add("Soubor není ukončen značkou [STOP] – při uložení bude doplněna.");
            }
            return document;
        }

        private static Pathogen parsePathogen(String line) {
            String[] fields = line.split("\t", -1);
            if (fields.length < ETDFL_COLUMNS) {
                throw new IllegalArgumentException("očekáváno " + ETDFL_COLUMNS
                        + " sloupců oddělených tabulátorem, nalezeno " + fields.length);
            }
            for (int i = ETDFL_COLUMNS; i < fields.length; i++) {
                if (!fields[i].isBlank()) {
                    throw new IllegalArgumentException("očekáváno " + ETDFL_COLUMNS
                            + " sloupců oddělených tabulátorem, nalezeno " + fields.length);
                }
            }
            Pathogen pathogen = new Pathogen();
            pathogen.setName(fields[0]);
            pathogen.setFrequencyStart(fields[1].isBlank() ? null : decimal(fields[1], "počáteční frekvence"));
            pathogen.setFrequencyEnd(decimal(fields[2], "frekvence"));
            pathogen.setOffset(decimal(fields[3], "krok"));
            pathogen.setFrequencyUnit(unit(fields[4]));
            pathogen.setDurationHours(integer(fields[5], "hodiny"));
            pathogen.setDurationMins(integer(fields[6], "minuty"));
            pathogen.setDurationSecs(integer(fields[7], "sekundy"));
            return pathogen;
        }

        private static BigDecimal decimal(String text, String what) {
            try {
                return new BigDecimal(text.strip().replace(',', '.'));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("neplatná hodnota „" + text.strip() + "“ (" + what + ")");
            }
        }

        private static int integer(String text, String what) {
            try {
                return Integer.parseInt(text.strip());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("neplatná hodnota „" + text.strip() + "“ (" + what + ")");
            }
        }

        private static Unit unit(String text) {
            for (Unit unit : Unit.values()) {
                if (unit.getSymbol().equalsIgnoreCase(text.strip())) {
                    return unit;
                }
            }
            throw new IllegalArgumentException("neznámá jednotka „" + text.strip() + "“");
        }
    }

    // ---------------------------------------------------------------------------------------------------- CAFL

    private static CaflDocument parseCafl(List<String> lines) throws UnsupportedFormatException {
        CaflParser parser = new CaflParser();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (!line.isEmpty()) {
                parser.accept(line, i + 1);
            }
        }
        return parser.finish();
    }

    /**
     * State of reading a file with programs and subprograms line by line.
     */
    private static final class CaflParser {

        private final CaflDocument document = new CaflDocument();
        private Program current;
        private int currentLine;
        /** Number of subprograms announced by the header of the current program. */
        private int declared;
        private int valid;
        private int invalid;

        private void accept(String line, int lineNumber) {
            try {
                if (line.startsWith("#")) {
                    acceptSubprogram(line, lineNumber);
                } else {
                    acceptProgram(line, lineNumber);
                }
                valid++;
            } catch (IllegalArgumentException e) {
                invalid++;
                warn(document, lineNumber, e.getMessage() + " – řádek byl přeskočen");
            }
        }

        private void acceptSubprogram(String line, int lineNumber) {
            if (current == null) {
                throw new IllegalArgumentException("podprogram bez programu");
            }
            current.getSubprograms().add(parseSubprogram(line, lineNumber));
        }

        private void acceptProgram(String line, int lineNumber) {
            checkDeclaredCount();
            current = null;
            int first = line.indexOf(',');
            int last = line.lastIndexOf(',');
            if (first < 0 || first == last) {
                throw new IllegalArgumentException("očekáván řádek programu ve tvaru číslo,název,počet");
            }
            Program program = new Program();
            program.setNumber(lenientLong(line.substring(0, first), "číslo programu", lineNumber));
            program.setName(line.substring(first + 1, last));
            declared = (int) lenientLong(line.substring(last + 1), "počet podprogramů", lineNumber);
            document.getPrograms().add(program);
            current = program;
            currentLine = lineNumber;
        }

        private CaflDocument finish() throws UnsupportedFormatException {
            checkDeclaredCount();
            if (document.getPrograms().isEmpty() || invalid > valid) {
                throw new UnsupportedFormatException("Soubor neobsahuje žádné čitelné programy.");
            }
            return document;
        }

        /**
         * Reports a program whose header announces another number of subprograms than it really has.
         */
        private void checkDeclaredCount() {
            if (current != null && current.getSubprograms().size() != declared) {
                warn(document, currentLine, "program „" + current.getName() + "“ uvádí " + declared
                        + " podprogramů, ale obsahuje jich " + current.getSubprograms().size()
                        + " – při uložení bude počet opraven");
            }
        }

        private Subprogram parseSubprogram(String line, int lineNumber) {
            String[] fields = line.split(",", -1);
            if (fields.length < CAFL_COLUMNS) {
                throw new IllegalArgumentException("očekáváno " + CAFL_COLUMNS + " hodnot oddělených čárkou, nalezeno "
                        + fields.length);
            }
            if (fields.length > CAFL_COLUMNS) {
                warn(document, lineNumber, "řádek má " + fields.length + " hodnot místo " + CAFL_COLUMNS
                        + " – nadbytečné hodnoty byly ignorovány, zkontrolujte prosím podprogram");
            }
            Subprogram subprogram = new Subprogram();
            subprogram.setSequence((int) lenientLong(fields[1], "pořadí", lineNumber));
            subprogram.setFrequencyHzStart(lenientLong(fields[2], "počáteční frekvence", lineNumber));
            subprogram.setFrequencyHzEnd(lenientLong(fields[3], "koncová frekvence", lineNumber));
            subprogram.setDurationMins((int) lenientLong(fields[4], "délka", lineNumber));
            subprogram.setWaveform((int) lenientLong(fields[5], "průběh", lineNumber));
            subprogram.setAmplitude((int) lenientLong(fields[6], "amplituda", lineNumber));
            subprogram.setOffset((int) lenientLong(fields[7], "offset", lineNumber));
            subprogram.setReserved((int) lenientLong(fields[8], "rezerva", lineNumber));
            return subprogram;
        }

        /**
         * Parses a whole number, tolerating surrounding white space. Garbage after the number is ignored
         * with a warning.
         */
        private long lenientLong(String text, String what, int lineNumber) {
            String trimmed = text.strip();
            int digitsFrom = trimmed.startsWith("-") || trimmed.startsWith("+") ? 1 : 0;
            int end = digitsFrom;
            while (end < trimmed.length() && trimmed.charAt(end) >= '0' && trimmed.charAt(end) <= '9') {
                end++;
            }
            if (end == digitsFrom) {
                throw new IllegalArgumentException("neplatná hodnota „" + trimmed + "“ (" + what + ")");
            }
            String number = trimmed.substring(0, end);
            if (!trimmed.substring(end).isBlank()) {
                warn(document, lineNumber, "hodnota „" + trimmed + "“ (" + what + ") byla načtena jako " + number);
            }
            try {
                return Long.parseLong(number);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("neplatná hodnota „" + trimmed + "“ (" + what + ")");
            }
        }
    }
}
