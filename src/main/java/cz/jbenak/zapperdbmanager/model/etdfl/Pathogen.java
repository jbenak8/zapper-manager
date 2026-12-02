package cz.jbenak.zapperdbmanager.model.etdfl;

import java.math.BigDecimal;

@lombok.Data
public class Pathogen {

    private String name;
    private BigDecimal frequencyStart; // null if frequency should be constant during the whole subprogram
    private BigDecimal frequencyEnd;
    private BigDecimal offset; // zero if start frequency is null
    private Unit frequencyUnit;
    private int durationHours;
    private int durationMins;
    private int durationSecs;

    /**
     * Generates a string representation of the Pathogen object formatted for file output.
     * <p>
     * Column order as used by the device files:
     * {@code name, frequencyStart, frequencyEnd, offset, unit, hours, mins, secs}.
     * The start frequency column stays empty for a constant frequency.
     *
     * @return line formatted string with tab-separated values representing the properties of the Pathogen.
     */
    public String toFileFormattedString() {
        String frequencyStartValue = frequencyStart != null ? frequencyStart.setScale(3, java.math.RoundingMode.HALF_UP).toPlainString() : "";
        BigDecimal frequencyEndValue = frequencyEnd != null ? frequencyEnd.setScale(3, java.math.RoundingMode.HALF_UP) : BigDecimal.ZERO;
        return String.join("\t",
                name != null ? name : "",
                frequencyStartValue,
                frequencyEndValue.toPlainString(),
                formatOffset(offset),
                frequencyUnit != null ? frequencyUnit.getSymbol() : "",
                Integer.toString(durationHours),
                Integer.toString(durationMins),
                Integer.toString(durationSecs));
    }

    /**
     * Whole numbers are written without decimals ("0", "1"), fractions with at least three decimals ("0.020").
     * The scale of a value read from a file is kept, so an untouched line is written back unchanged.
     */
    private static String formatOffset(BigDecimal value) {
        if (value == null) {
            return "0";
        }
        if (value.scale() <= 0) {
            return value.toBigInteger().toString();
        }
        return value.setScale(Math.max(3, value.scale()), java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
