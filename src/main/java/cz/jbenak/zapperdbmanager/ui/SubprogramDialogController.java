package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.model.cafl.Subprogram;
import cz.jbenak.zapperdbmanager.service.Formats;
import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXTextField;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;

import java.math.BigDecimal;

/**
 * Controller of {@code subprogram-dialog.fxml}: form of one subprogram.
 * Frequencies are entered in Hz and stored in thousandths of Hz as in the file.
 */
public class SubprogramDialogController extends DialogController {

    /** Caption of the field with a constant frequency, used in messages as well. */
    private static final String FREQUENCY = "Frekvence";

    @FXML
    private Label titleLabel;
    @FXML
    private Label subtitleLabel;
    @FXML
    private ToggleGroup modeGroup;
    @FXML
    private ToggleButton constantToggle;
    @FXML
    private ToggleButton rangeToggle;
    @FXML
    private MFXTextField startField;
    @FXML
    private MFXTextField endField;
    @FXML
    private MFXTextField durationField;
    @FXML
    private Label frequencyHintLabel;
    @FXML
    private MFXTextField waveformField;
    @FXML
    private MFXTextField amplitudeField;
    @FXML
    private MFXTextField offsetField;
    @FXML
    private MFXTextField reservedField;
    @FXML
    private Label messageLabel;
    @FXML
    private MFXButton confirmButton;

    private int sequence;
    private Subprogram result;

    @FXML
    private void initialize() {
        showMessage(messageLabel, null, true);
        PathogenDialogController.keepOneSelected(modeGroup);
        modeGroup.selectedToggleProperty().addListener((observable, oldValue, newValue) -> updateMode());
        startField.textProperty().addListener((observable, oldValue, newValue) -> updateHint());
        endField.textProperty().addListener((observable, oldValue, newValue) -> updateHint());
        updateMode();
    }

    /**
     * @param source values shown in the form (the object itself is never modified), {@code null} for defaults
     */
    void configure(String title, String subtitle, String confirmText, Subprogram source) {
        titleLabel.setText(title);
        subtitleLabel.setText(subtitle);
        confirmButton.setText(confirmText);
        if (source == null) {
            durationField.setText("10");
            waveformField.setText("0");
            amplitudeField.setText("10");
            offsetField.setText("0");
            reservedField.setText("0");
            return;
        }
        sequence = source.getSequence();
        boolean range = source.getFrequencyHzStart() != source.getFrequencyHzEnd();
        (range ? rangeToggle : constantToggle).setSelected(true);
        startField.setText(range ? Formats.hertz(source.getFrequencyHzStart()) : "");
        endField.setText(Formats.hertz(source.getFrequencyHzEnd()));
        durationField.setText(Integer.toString(source.getDurationMins()));
        waveformField.setText(Integer.toString(source.getWaveform()));
        amplitudeField.setText(Integer.toString(source.getAmplitude()));
        offsetField.setText(Integer.toString(source.getOffset()));
        reservedField.setText(Integer.toString(source.getReserved()));
        updateMode();
    }

    /**
     * @return new subprogram with the entered values, {@code null} when the dialog was cancelled.
     */
    Subprogram getResult() {
        return isConfirmed() ? result : null;
    }

    private void updateMode() {
        boolean range = rangeToggle.isSelected();
        startField.setVisible(range);
        startField.setManaged(range);
        endField.setFloatingText(range ? "Do" : FREQUENCY);
        updateHint();
    }

    /**
     * Shows the entered frequency in the most readable unit, e.g. "= 2.72 kHz".
     */
    private void updateHint() {
        String hint = "";
        try {
            Subprogram preview = new Subprogram();
            long end = milliHertz(endField.getText(), FREQUENCY);
            preview.setFrequencyHzEnd(end);
            preview.setFrequencyHzStart(rangeToggle.isSelected() ? milliHertz(startField.getText(), "Od") : end);
            hint = "= " + Formats.frequency(preview);
        } catch (IllegalArgumentException e) {
            // incomplete input, nothing to preview
        }
        frequencyHintLabel.setText(hint);
    }

    @FXML
    private void onConfirm() {
        try {
            boolean range = rangeToggle.isSelected();
            Subprogram subprogram = new Subprogram();
            subprogram.setSequence(sequence);
            long end = milliHertz(endField.getText(), range ? "Do" : FREQUENCY);
            subprogram.setFrequencyHzEnd(end);
            subprogram.setFrequencyHzStart(range ? milliHertz(startField.getText(), "Od") : end);
            subprogram.setDurationMins(Validators.wholeNumber(durationField.getText(), "Délka"));
            if (subprogram.getDurationMins() <= 0) {
                throw new IllegalArgumentException("Zadejte délku delší než nula.");
            }
            subprogram.setWaveform(Validators.wholeNumber(waveformField.getText(), "Průběh"));
            subprogram.setAmplitude(Validators.wholeNumber(amplitudeField.getText(), "Amplituda"));
            subprogram.setOffset(Validators.wholeNumber(offsetField.getText(), "Offset"));
            subprogram.setReserved(Validators.wholeNumber(reservedField.getText(), "Rezerva"));
            result = subprogram;
            confirm();
        } catch (IllegalArgumentException e) {
            showMessage(messageLabel, e.getMessage(), true);
        }
    }

    private static long milliHertz(String text, String what) {
        BigDecimal hertz = Validators.decimal(text, what);
        return hertz.movePointRight(3).longValueExact();
    }

    @Override
    protected void onDefaultAction() {
        onConfirm();
    }

    @Override
    protected Node getInitialFocus() {
        return endField;
    }
}
