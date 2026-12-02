package cz.jbenak.zapperdbmanager.model.cafl;

@lombok.Data
public class Subprogram {

    private int sequence;
    private long frequencyHzStart; // stored in the file in thousandths of Hz (2720000 = 2720 Hz)
    private long frequencyHzEnd;   // stored in the file in thousandths of Hz, equal to start for a constant frequency
    private int durationMins;
    private int waveform;
    private int amplitude;
    private int offset;
    private int reserved;

    /**
     * Generates the subprogram line formatted for file output.
     * @return comma-separated line starting with the hash mark, e.g. {@code #,0,2720000,2720000,10,0,10,0,0}.
     */
    public String toFileFormattedString() {
        return String.join(",",
                "#",
                Integer.toString(sequence),
                Long.toString(frequencyHzStart),
                Long.toString(frequencyHzEnd),
                Integer.toString(durationMins),
                Integer.toString(waveform),
                Integer.toString(amplitude),
                Integer.toString(offset),
                Integer.toString(reserved));
    }
}
