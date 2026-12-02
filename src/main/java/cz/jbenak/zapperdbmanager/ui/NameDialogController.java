package cz.jbenak.zapperdbmanager.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXTextField;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;

import java.util.function.Function;

/**
 * Controller of {@code name-dialog.fxml}: asks for one name (group, program, catalog).
 */
public class NameDialogController extends DialogController {

    @FXML
    private Label titleLabel;
    @FXML
    private Label subtitleLabel;
    @FXML
    private MFXTextField nameField;
    @FXML
    private Label messageLabel;
    @FXML
    private MFXButton confirmButton;

    private Function<String, String> validator = value -> null;

    @FXML
    private void initialize() {
        showMessage(messageLabel, null, true);
        nameField.textProperty().addListener((observable, oldValue, newValue) ->
                showMessage(messageLabel, Validators.asciiHint(newValue), false));
    }

    void configure(String title, String subtitle, String fieldLabel, String initialValue, String confirmText,
                   Function<String, String> validator) {
        titleLabel.setText(title);
        subtitleLabel.setText(subtitle);
        boolean hasSubtitle = subtitle != null && !subtitle.isBlank();
        subtitleLabel.setVisible(hasSubtitle);
        subtitleLabel.setManaged(hasSubtitle);
        nameField.setFloatingText(fieldLabel);
        nameField.setText(initialValue != null ? initialValue : "");
        confirmButton.setText(confirmText);
        this.validator = validator;
    }

    String getValue() {
        return nameField.getText().strip();
    }

    @FXML
    private void onConfirm() {
        String error = validator.apply(nameField.getText());
        if (error != null) {
            showMessage(messageLabel, error, true);
            return;
        }
        confirm();
    }

    @Override
    protected void onDefaultAction() {
        onConfirm();
    }

    @Override
    protected Node getInitialFocus() {
        return nameField;
    }
}
