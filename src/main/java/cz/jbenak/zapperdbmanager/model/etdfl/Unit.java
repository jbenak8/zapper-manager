package cz.jbenak.zapperdbmanager.model.etdfl;

@lombok.Getter
@lombok.RequiredArgsConstructor
public enum Unit {

    HZ("Hz"),
    KHZ("kHz");

    /** Text of the unit as it is written to the file. */
    private final String symbol;
}
