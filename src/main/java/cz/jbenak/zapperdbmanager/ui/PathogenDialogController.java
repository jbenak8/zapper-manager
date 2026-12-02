package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.model.etdfl.Pathogen;
import cz.jbenak.zapperdbmanager.model.etdfl.Unit;
import cz.jbenak.zapperdbmanager.service.CatalogConverter;
import cz.jbenak.zapperdbmanager.service.Formats;
import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXTextField;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Controller of {@code pathogen-dialog.fxml}: form of one pathogen.
 */
public class PathogenDialogController extends DialogController {

    @FXML
    private Label titleLabel;
    @FXML
    private Label subtitleLabel;
    @FXML
    private MFXTextField nameField;
    @FXML
    private ToggleGroup modeGroup;
    @FXML
    private ToggleButton constantToggle;
    @FXML
    private ToggleButton rangeToggle;
    @FXML
    private ToggleGroup unitGroup;
    @FXML
    private ToggleButton hzToggle;
    @FXML
    private ToggleButton khzToggle;
    @FXML
    private MFXTextField startField;
    @FXML
    private MFXTextField endField;
    @FXML
    private MFXTextField stepField;
    @FXML
    private MFXButton computeStepButton;
    @FXML
    private MFXTextField hoursField;
    @FXML
    private MFXTextField minsField;
    @FXML
    private MFXTextField secsField;
    @FXML
    private Label messageLabel;
    @FXML
    private MFXButton confirmButton;

    /** Step of a constant frequency is not editable; the original value is kept. */
    private BigDecimal constantOffset = BigDecimal.ZERO;
    private Pathogen result;

    @FXML
    private void initialize() {
        showMessage(messageLabel, null, true);
        keepOneSelected(modeGroup);
        keepOneSelected(unitGroup);
        modeGroup.selectedToggleProperty().addListener((observable, oldValue, newValue) -> updateMode());
        nameField.textProperty().addListener((observable, oldValue, newValue) ->
                showMessage(messageLabel, Validators.asciiHint(newValue), false));
        updateMode();
    }

    /**
     * @param source values shown in the form (the object itself is never modified), {@code null} for defaults
     */
    void configure(String title, String subtitle, String confirmText, Pathogen source) {
        titleLabel.setText(title);
        subtitleLabel.setText(subtitle);
        confirmButton.setText(confirmText);
        if (source == null) {
            hoursField.setText("0");
            minsField.setText("3");
            secsField.setText("0");
            return;
        }
        nameField.setText(source.getName());
        boolean range = source.getFrequencyStart() != null;
        (range ? rangeToggle : constantToggle).setSelected(true);
        (source.getFrequencyUnit() == Unit.HZ ? hzToggle : khzToggle).setSelected(true);
        startField.setText(range ? Formats.decimal(source.getFrequencyStart()) : "");
        endField.setText(Formats.decimal(source.getFrequencyEnd()));
        if (range) {
            stepField.setText(Formats.plain(source.getOffset()));
        } else if (source.getOffset() != null) {
            constantOffset = source.getOffset();
        }
        hoursField.setText(Integer.toString(source.getDurationHours()));
        minsField.setText(Integer.toString(source.getDurationMins()));
        secsField.setText(Integer.toString(source.getDurationSecs()));
        updateMode();
    }

    /**
     * @return new pathogen with the entered values, {@code null} when the dialog was cancelled.
     */
    Pathogen getResult() {
        return isConfirmed() ? result : null;
    }

    private void updateMode() {
        boolean range = rangeToggle.isSelected();
        for (Node node : new Node[]{startField, stepField, computeStepButton}) {
            node.setVisible(range);
            node.setManaged(range);
        }
        endField.setFloatingText(range ? "Do" : "Frekvence");
    }

    @FXML
    private void onComputeStep() {
        try {
            BigDecimal start = Validators.decimal(startField.getText(), "Od");
            BigDecimal end = Validators.decimal(endField.getText(), "Do");
            long seconds = durationSeconds();
            if (seconds <= 0) {
                throw new IllegalArgumentException("Pro dopočet kroku nejprve zadejte délku.");
            }
            stepField.setText(Formats.plain(CatalogConverter.sweepStep(start, end, seconds)));
            showMessage(messageLabel, null, true);
        } catch (IllegalArgumentException e) {
            showMessage(messageLabel, e.getMessage(), true);
        }
    }

    @FXML
    private void onConfirm() {
        try {
            String nameError = Validators.pathogenName(nameField.getText());
            if (nameError != null) {
                throw new IllegalArgumentException(nameError);
            }
            boolean range = rangeToggle.isSelected();
            Pathogen pathogen = new Pathogen();
            pathogen.setName(nameField.getText().strip());
            pathogen.setFrequencyUnit(hzToggle.isSelected() ? Unit.HZ : Unit.KHZ);
            BigDecimal end = Validators.decimal(endField.getText(), range ? "Do" : "Frekvence");
            pathogen.setFrequencyEnd(end.setScale(3, RoundingMode.HALF_UP));
            if (range) {
                BigDecimal start = Validators.decimal(startField.getText(), "Od");
                pathogen.setFrequencyStart(start.setScale(3, RoundingMode.HALF_UP));
                pathogen.setOffset(Validators.decimal(stepField.getText(), "Krok"));
            } else {
                pathogen.setFrequencyStart(null);
                pathogen.setOffset(constantOffset);
            }
            pathogen.setDurationHours(Validators.wholeNumber(hoursField.getText(), "Hodiny"));
            pathogen.setDurationMins(Validators.wholeNumber(minsField.getText(), "Minuty"));
            pathogen.setDurationSecs(Validators.wholeNumber(secsField.getText(), "Sekundy"));
            if (durationSeconds() <= 0) {
                throw new IllegalArgumentException("Zadejte délku delší než nula.");
            }
            result = pathogen;
            confirm();
        } catch (IllegalArgumentException e) {
            showMessage(messageLabel, e.getMessage(), true);
        }
    }

    private long durationSeconds() {
        return Validators.wholeNumber(hoursField.getText(), "Hodiny") * 3600L
                + Validators.wholeNumber(minsField.getText(), "Minuty") * 60L
                + Validators.wholeNumber(secsField.getText(), "Sekundy");
    }

    /**
     * Segmented toggle buttons behave like radio buttons: the selected one cannot be switched off.
     */
    static void keepOneSelected(ToggleGroup group) {
        group.selectedToggleProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue == null && oldValue != null) {
                oldValue.setSelected(true);
            }
        });
    }

    @Override
    protected void onDefaultAction() {
        onConfirm();
    }

    @Override
    protected Node getInitialFocus() {
        return nameField.getText().isBlank() ? nameField : endField;
    }
}
