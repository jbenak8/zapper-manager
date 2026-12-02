package cz.jbenak.zapperdbmanager.document;

import cz.jbenak.zapperdbmanager.model.cafl.Program;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.model.etdfl.Unit;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentRoundTripTest {

    private static final String ETDFL = String.join("\r\n",
            "[Covid Podzim 25]",
            "B1\t\t486.787\t0\tkHz\t0\t5\t0",
            "B6\t188.500\t190.500\t0.002\tkHz\t0\t15\t0",
            "B6\t610.000\t628.000\t0.020\tkHz\t0\t10\t0",
            "[Streptococcus]",
            "Streptococcus Haemolyt.\t\t728.000\t1\tHz\t0\t3\t0",
            "Ostruhy\t1.200\t1.200\t0.000\tHz\t1\t10\t30",
            "[STOP]",
            "");

    private static final String CAFL = String.join("\r\n",
            "0,ACIDOZA,3",
            "#,0,19000,21000,17,0,10,0,0",
            "#,1,145000,146000,17,0,10,0,0",
            "#,2,727000,880000,27,0,10,0,0",
            "1,ADENOVIRUS,1",
            "#,0,391000000,394000000,10,0,10,0,0",
            "");

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void etdflIsReadIntoGroupsOfPathogens() throws Exception {
        EtdflDocument document = assertInstanceOf(EtdflDocument.class, DocumentReader.parse(bytes(ETDFL)));

        assertEquals(2, document.getGroupCount());
        assertEquals(5, document.getItemCount());
        assertTrue(document.getWarnings().isEmpty());

        Group covid = document.getGroups().get(0);
        assertEquals("Covid Podzim 25", covid.getName());
        Pathogen constant = covid.getPathogens().get(0);
        assertEquals("B1", constant.getName());
        assertNull(constant.getFrequencyStart());
        assertEquals(new BigDecimal("486.787"), constant.getFrequencyEnd());
        assertEquals(Unit.KHZ, constant.getFrequencyUnit());
        assertEquals(5, constant.getDurationMins());

        Pathogen range = covid.getPathogens().get(1);
        assertEquals(new BigDecimal("188.500"), range.getFrequencyStart());
        assertEquals(new BigDecimal("190.500"), range.getFrequencyEnd());
        assertEquals(new BigDecimal("0.002"), range.getOffset());
        assertEquals(15, range.getDurationMins());
    }

    @Test
    void untouchedEtdflIsWrittenBackByteForByte() throws Exception {
        FrequencyDocument document = DocumentReader.parse(bytes(ETDFL));
        assertArrayEquals(bytes(ETDFL), DocumentWriter.toBytes(document));
    }

    @Test
    void untouchedCaflIsWrittenBackByteForByte() throws Exception {
        CaflDocument document = assertInstanceOf(CaflDocument.class, DocumentReader.parse(bytes(CAFL)));

        assertEquals(2, document.getGroupCount());
        assertEquals(4, document.getItemCount());
        Program acidosis = document.getPrograms().get(0);
        assertEquals("ACIDOZA", acidosis.getName());
        assertEquals(19000, acidosis.getSubprograms().get(0).getFrequencyHzStart());
        assertEquals(21000, acidosis.getSubprograms().get(0).getFrequencyHzEnd());
        assertEquals(17, acidosis.getSubprograms().get(0).getDurationMins());
        assertArrayEquals(bytes(CAFL), DocumentWriter.toBytes(document));
    }

    @Test
    void byteOrderMarkIsPreserved() throws Exception {
        byte[] content = bytes("\uFEFF" + ETDFL);
        FrequencyDocument document = DocumentReader.parse(content);

        assertTrue(document.isByteOrderMark());
        assertEquals("Covid Podzim 25", ((EtdflDocument) document).getGroups().get(0).getName());
        assertArrayEquals(content, DocumentWriter.toBytes(document));
    }

    @Test
    void sloppyEtdflLinesAreNormalised() throws Exception {
        String sloppy = "[Program]\n"
                + "Cukrovka\t624.000\t626.000\t0,002\tHz\t0\t17\t00\n"
                + "broken line\n";
        EtdflDocument document = (EtdflDocument) DocumentReader.parse(bytes(sloppy));

        assertEquals(1, document.getItemCount());
        // one warning for the unreadable line, one for the missing [STOP]
        assertEquals(2, document.getWarnings().size());
        assertEquals("[Program]\r\nCukrovka\t624.000\t626.000\t0.002\tHz\t0\t17\t0\r\n[STOP]\r\n",
                new String(DocumentWriter.toBytes(document), StandardCharsets.UTF_8));
    }

    @Test
    void caflProblemsAreReportedAndCountIsCorrectedOnSave() throws Exception {
        String sloppy = "7,Test,5\r\n"
                + "#,0,600,600,0,10,0,10,0,0\r\n"
                + "#,1,1100,1100,10,0,10,0,0  \r\n";
        CaflDocument document = (CaflDocument) DocumentReader.parse(bytes(sloppy));

        assertEquals(2, document.getItemCount());
        // too many values on one line + declared count differs from the real one
        assertEquals(2, document.getWarnings().size());
        assertEquals("7,Test,2\r\n#,0,600,600,0,10,0,10,0\r\n#,1,1100,1100,10,0,10,0,0\r\n",
                new String(DocumentWriter.toBytes(document), StandardCharsets.UTF_8));
    }

    @Test
    void renumberingKeepsProgramsAndSubprogramsSequential() throws Exception {
        CaflDocument document = (CaflDocument) DocumentReader.parse(bytes(CAFL));
        Program first = document.getPrograms().remove(0);
        document.getPrograms().add(first);
        first.getSubprograms().remove(0);
        document.renumberPrograms();
        CaflDocument.renumberSubprograms(first);

        assertEquals(0, document.getPrograms().get(0).getNumber());
        assertEquals("1,ACIDOZA,2", first.toFileFormattedString());
        assertEquals("#,0,145000,146000,17,0,10,0,0", first.getSubprograms().get(0).toFileFormattedString());
    }

    @Test
    void otherFilesAreRejected() {
        assertThrows(UnsupportedFormatException.class, () -> DocumentReader.parse(bytes("Just some notes\r\n")));
        assertThrows(UnsupportedFormatException.class, () -> DocumentReader.parse(bytes("[section]\r\nkey=value\r\n")));
        assertThrows(UnsupportedFormatException.class, () -> DocumentReader.parse(new byte[]{'P', 'K', 0, 1}));
        assertThrows(UnsupportedFormatException.class, () -> DocumentReader.parse(new byte[0]));
    }

    @Test
    void touchMarksDocumentDirtyUntilSaved() throws Exception {
        FrequencyDocument document = DocumentReader.parse(bytes(ETDFL));
        assertFalse(document.isDirty());
        document.touch();
        assertTrue(document.isDirty());
        document.markSaved(java.nio.file.Path.of("catalog.txt"));
        assertFalse(document.isDirty());
        assertEquals("catalog.txt", document.getName());
    }
}
