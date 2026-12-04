package cz.jbenak.zapperdbmanager.ui;

import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.stage.Stage;

/**
 * Base of the controllers of modal dialogs opened by {@link Dialogs#open}.
 */
public abstract class DialogController {

    private Stage stage;
    private boolean confirmed;

    void attach(Stage stage) {
        this.stage = stage;
    }

    protected Stage getStage() {
        return stage;
    }

    /**
     * @return true when the dialog was closed by its confirming button.
     */
    public boolean isConfirmed() {
        return confirmed;
    }

    protected void confirm() {
        confirmed = true;
        stage.close();
    }

    @FXML
    protected void onCancel() {
        confirmed = false;
        stage.close();
    }

    /**
     * Resizes the dialog after its texts changed, so that longer ones are shown whole.
     */
    protected void fitToContent() {
        if (stage != null) {
            stage.sizeToScene();
        }
    }

    /**
     * Called when the user presses Enter anywhere in the dialog.
     */
    protected void onDefaultAction() {
    }

    /**
     * @return control which gets the focus when the dialog is shown, or {@code null}.
     */
    protected Node getInitialFocus() {
        return null;
    }

    /**
     * Shows or hides a message below the form.
     *
     * @param label   label reserved for messages
     * @param message text to show, {@code null} hides the label
     * @param error   true for an error (red), false for a hint (amber)
     */
    protected static void showMessage(Label label, String message, boolean error) {
        boolean visible = message != null && !message.isBlank();
        label.setText(visible ? message : "");
        label.setVisible(visible);
        label.setManaged(visible);
        label.getStyleClass().removeAll("error-label", "warning-label");
        label.getStyleClass().add(error ? "error-label" : "warning-label");
        if (label.getScene() != null && label.getScene().getWindow() != null) {
            label.getScene().getWindow().sizeToScene();
        }
    }
}
