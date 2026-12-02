package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Texts shown to the user: frequencies, durations, Czech plurals and text normalisation for searching.
 */
public final class Formats {

    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    /** Separator of the parts of summaries shown in the user interface, e.g. "3 skupiny  •  12 položek". */
    public static final String SEPARATOR = "  •  ";

    private static final String RANGE_SEPARATOR = " – ";

    private Formats() {
    }

    // ------------------------------------------------------------------------------------------------ pathogens

    /**
     * @return e.g. {@code 377.500 kHz} for a constant frequency or {@code 366.000 – 389.000 kHz} for a range.
     */
    public static String frequency(Pathogen pathogen) {
        String unit = pathogen.getFrequencyUnit() != null ? " " + pathogen.getFrequencyUnit().getSymbol() : "";
        String end = decimal(pathogen.getFrequencyEnd());
        if (pathogen.getFrequencyStart() == null) {
            return end + unit;
        }
        return decimal(pathogen.getFrequencyStart()) + RANGE_SEPARATOR + end + unit;
    }

    /**
     * @return step of the frequency sweep, empty when it is zero.
     */
    public static String step(Pathogen pathogen) {
        BigDecimal offset = pathogen.getOffset();
        if (offset == null || offset.signum() == 0) {
            return "";
        }
        return plain(offset);
    }

    public static String duration(Pathogen pathogen) {
        return duration(pathogen.getDurationHours(), pathogen.getDurationMins(), pathogen.getDurationSecs());
    }

    /**
     * @return e.g. {@code 3 min}, {@code 16 min 40 s} or {@code 1 h 5 min}.
     */
    public static String duration(int hours, int mins, int secs) {
        StringBuilder text = new StringBuilder();
        if (hours != 0) {
            text.append(hours).append(" h");
        }
        if (mins != 0) {
            text.append(text.isEmpty() ? "" : " ").append(mins).append(" min");
        }
        if (secs != 0 || text.isEmpty()) {
            text.append(text.isEmpty() ? "" : " ").append(secs).append(" s");
        }
        return text.toString();
    }

    /**
     * @return frequency with exactly three decimals as it is written to the file.
     */
    public static String decimal(BigDecimal value) {
        return value == null ? "" : value.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * @return number without needless trailing zeros.
     */
    public static String plain(BigDecimal value) {
        if (value == null) {
            return "";
        }
        if (value.signum() == 0) {
            return "0";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    // ---------------------------------------------------------------------------------------------- subprograms

    /**
     * @return e.g. {@code 2.72 kHz} for a constant frequency or {@code 19 – 21 Hz} for a range.
     */
    public static String frequency(Subprogram subprogram) {
        long start = subprogram.getFrequencyHzStart();
        long end = subprogram.getFrequencyHzEnd();
        if (start == end) {
            return milliHertz(end);
        }
        int exponent = unitExponent(Math.max(Math.abs(start), Math.abs(end)));
        return scaled(start, exponent) + RANGE_SEPARATOR + scaled(end, exponent) + " " + unitName(exponent);
    }

    /**
     * Formats a frequency stored in thousandths of Hz using the most readable unit.
     */
    public static String milliHertz(long milliHertz) {
        int exponent = unitExponent(Math.abs(milliHertz));
        return scaled(milliHertz, exponent) + " " + unitName(exponent);
    }

    /**
     * @return frequency stored in thousandths of Hz converted to Hz, without needless zeros.
     */
    public static String hertz(long milliHertz) {
        return scaled(milliHertz, 3);
    }

    private static int unitExponent(long milliHertz) {
        if (milliHertz >= 1_000_000_000L) {
            return 9;
        }
        return milliHertz >= 1_000_000L ? 6 : 3;
    }

    private static String unitName(int exponent) {
        return switch (exponent) {
            case 9 -> "MHz";
            case 6 -> "kHz";
            default -> "Hz";
        };
    }

    private static String scaled(long value, int exponent) {
        return plain(BigDecimal.valueOf(value).movePointLeft(exponent));
    }

    // ---------------------------------------------------------------------------------------------------- texts

    /**
     * @return count with the right Czech form of the noun, e.g. {@code 1 skupina}, {@code 3 skupiny}, {@code 12 skupin}.
     */
    public static String plural(long count, String one, String few, String many) {
        String noun;
        if (count == 1) {
            noun = one;
        } else if (count >= 2 && count <= 4) {
            noun = few;
        } else {
            noun = many;
        }
        return count(count) + " " + noun;
    }

    /**
     * @return number with thousands separated by a non-breaking space.
     */
    public static String count(long count) {
        return String.format(Locale.ROOT, "%,d", count).replace(',', '\u00A0');
    }

    /**
     * @return lower-cased text without diacritics, used for case and accent insensitive searching.
     */
    public static String normalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        return DIACRITICS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /**
     * @return true when the text contains characters outside of plain ASCII (e.g. Czech diacritics).
     */
    public static boolean hasNonAscii(String text) {
        return text != null && text.chars().anyMatch(c -> c > 127);
    }
}
