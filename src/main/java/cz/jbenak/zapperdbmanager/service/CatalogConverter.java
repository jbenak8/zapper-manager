package cz.jbenak.zapperdbmanager.service;

import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.model.etdfl.Unit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Copies model objects and converts programs/subprograms to the catalog format {@code Group<Pathogen>}.
 */
public final class CatalogConverter {

    /** Smallest step of a frequency sweep which fits the three decimals of the file format. */
    private static final BigDecimal MIN_STEP = new BigDecimal("0.001");

    private CatalogConverter() {
    }

    public static Pathogen copyOf(Pathogen source) {
        Pathogen copy = new Pathogen();
        copy.setName(source.getName());
        copy.setFrequencyStart(source.getFrequencyStart());
        copy.setFrequencyEnd(source.getFrequencyEnd());
        copy.setOffset(source.getOffset());
        copy.setFrequencyUnit(source.getFrequencyUnit());
        copy.setDurationHours(source.getDurationHours());
        copy.setDurationMins(source.getDurationMins());
        copy.setDurationSecs(source.getDurationSecs());
        return copy;
    }

    public static Group copyOf(Group source) {
        return groupOf(source.getName(), source.getPathogens());
    }

    /**
     * @return new group with the given name containing copies of the given pathogens.
     */
    public static Group groupOf(String name, List<Pathogen> pathogens) {
        Group group = new Group();
        group.setName(name);
        List<Pathogen> copies = new ArrayList<>(pathogens.size());
        for (Pathogen pathogen : pathogens) {
            copies.add(copyOf(pathogen));
        }
        group.setPathogens(copies);
        return group;
    }

    public static Subprogram copyOf(Subprogram source) {
        Subprogram copy = new Subprogram();
        copy.setSequence(source.getSequence());
        copy.setFrequencyHzStart(source.getFrequencyHzStart());
        copy.setFrequencyHzEnd(source.getFrequencyHzEnd());
        copy.setDurationMins(source.getDurationMins());
        copy.setWaveform(source.getWaveform());
        copy.setAmplitude(source.getAmplitude());
        copy.setOffset(source.getOffset());
        copy.setReserved(source.getReserved());
        return copy;
    }

    public static Program copyOf(Program source) {
        Program copy = new Program();
        copy.setNumber(source.getNumber());
        copy.setName(source.getName());
        List<Subprogram> copies = new ArrayList<>(source.getSubprograms().size());
        for (Subprogram subprogram : source.getSubprograms()) {
            copies.add(copyOf(subprogram));
        }
        copy.setSubprograms(copies);
        return copy;
    }

    /**
     * Converts a whole program to a group named after the program.
     */
    public static Group toGroup(Program program) {
        return toGroup(program, program.getSubprograms());
    }

    /**
     * Converts the chosen subprograms of a program to a group named after the program.
     */
    public static Group toGroup(Program program, List<Subprogram> subprograms) {
        Group group = new Group();
        group.setName(program.getName());
        List<Pathogen> pathogens = new ArrayList<>(subprograms.size());
        for (Subprogram subprogram : subprograms) {
            pathogens.add(toPathogen(program.getName(), subprogram));
        }
        group.setPathogens(pathogens);
        return group;
    }

    /**
     * Converts a subprogram to a pathogen.
     * <ul>
     *     <li>Frequencies are stored in thousandths of Hz; values from 1000 Hz up are converted to kHz.</li>
     *     <li>A frequency range gets a sweep step of one step per second of the duration.</li>
     *     <li>Waveform, amplitude and offset of the subprogram have no counterpart and are dropped.</li>
     * </ul>
     */
    public static Pathogen toPathogen(String name, Subprogram subprogram) {
        long start = subprogram.getFrequencyHzStart();
        long end = subprogram.getFrequencyHzEnd();
        boolean kiloHertz = Math.max(Math.abs(start), Math.abs(end)) >= 1_000_000L;
        int exponent = kiloHertz ? 6 : 3;

        Pathogen pathogen = new Pathogen();
        pathogen.setName(name);
        pathogen.setFrequencyUnit(kiloHertz ? Unit.KHZ : Unit.HZ);
        BigDecimal endValue = scaled(end, exponent);
        pathogen.setFrequencyEnd(endValue);
        if (start == end) {
            pathogen.setFrequencyStart(null);
            pathogen.setOffset(BigDecimal.ZERO);
        } else {
            BigDecimal startValue = scaled(start, exponent);
            pathogen.setFrequencyStart(startValue);
            pathogen.setOffset(sweepStep(startValue, endValue, subprogram.getDurationMins() * 60L));
        }
        int mins = Math.max(0, subprogram.getDurationMins());
        pathogen.setDurationHours(mins / 60);
        pathogen.setDurationMins(mins % 60);
        pathogen.setDurationSecs(0);
        return pathogen;
    }

    /**
     * @return step which sweeps the range in the given time with one step per second, at least 0.001.
     */
    public static BigDecimal sweepStep(BigDecimal start, BigDecimal end, long seconds) {
        if (seconds <= 0) {
            return MIN_STEP;
        }
        BigDecimal step = end.subtract(start).abs().divide(BigDecimal.valueOf(seconds), 3, RoundingMode.HALF_UP);
        return step.compareTo(MIN_STEP) < 0 ? MIN_STEP : step;
    }

    private static BigDecimal scaled(long milliHertz, int exponent) {
        return BigDecimal.valueOf(milliHertz).movePointLeft(exponent).setScale(3, RoundingMode.HALF_UP);
    }
}
