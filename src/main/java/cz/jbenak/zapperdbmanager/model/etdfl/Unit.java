package cz.jbenak.zapperdbmanager.model.etdfl;

@lombok.Getter
@lombok.RequiredArgsConstructor
public enum Unit {

    HZ("Hz"),
    KHZ("kHz");

    private final String unit;
}
