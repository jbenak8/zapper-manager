package cz.jbenak.zapperdbmanager.model;

import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.model.etdfl.Unit;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FileFormattedStringTest {

    private static Pathogen pathogen(String start, String end, String offset) {
        Pathogen pathogen = new Pathogen();
        pathogen.setName("B6");
        pathogen.setFrequencyStart(start != null ? new BigDecimal(start) : null);
        pathogen.setFrequencyEnd(new BigDecimal(end));
        pathogen.setOffset(offset != null ? new BigDecimal(offset) : null);
        pathogen.setFrequencyUnit(Unit.KHZ);
        pathogen.setDurationMins(15);
        return pathogen;
    }

    @Test
    void constantFrequencyLeavesStartColumnEmpty() {
        assertEquals("B6\t\t575.764\t0\tkHz\t0\t15\t0", pathogen(null, "575.764", "0").toFileFormattedString());
        assertEquals("B6\t\t575.000\t0\tkHz\t0\t15\t0", pathogen(null, "575", null).toFileFormattedString());
    }

    @Test
    void rangeIsWrittenWithThreeDecimals() {
        assertEquals("B6\t188.500\t190.500\t0.002\tkHz\t0\t15\t0",
                pathogen("188.5", "190.5", "0.002").toFileFormattedString());
    }

    @Test
    void offsetKeepsWholeNumbersAndPadsFractions() {
        assertEquals("B6\t\t1.000\t1\tkHz\t0\t15\t0", pathogen(null, "1", "1").toFileFormattedString());
        assertEquals("B6\t1.000\t2.000\t0.020\tkHz\t0\t15\t0", pathogen("1", "2", "0.02").toFileFormattedString());
        assertEquals("B6\t1.000\t2.000\t0.500\tkHz\t0\t15\t0", pathogen("1", "2", "0.5").toFileFormattedString());
        assertEquals("B6\t1.000\t1.000\t0.000\tkHz\t0\t15\t0", pathogen("1", "1", "0.000").toFileFormattedString());
    }

    @Test
    void groupProgramAndSubprogramLines() {
        Group group = new Group();
        group.setName("Herpesvirus");
        assertEquals("[Herpesvirus]", group.toFileFormattedString());

        Subprogram subprogram = new Subprogram();
        subprogram.setSequence(3);
        subprogram.setFrequencyHzStart(2720000);
        subprogram.setFrequencyHzEnd(2720000);
        subprogram.setDurationMins(10);
        subprogram.setAmplitude(10);
        assertEquals("#,3,2720000,2720000,10,0,10,0,0", subprogram.toFileFormattedString());

        Program program = new Program();
        program.setNumber(12);
        program.setName("Abscesy");
        program.getSubprograms().add(subprogram);
        assertEquals("12,Abscesy,1", program.toFileFormattedString());
    }
}
