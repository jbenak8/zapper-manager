package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.service.ClaudeInfoProvider;
import cz.jbenak.zapperdbmanager.service.InfoProvider.InfoResult;
import cz.jbenak.zapperdbmanager.store.Category;
import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXPasswordField;
import io.github.palexdev.materialfx.controls.MFXProgressSpinner;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Controller of {@code lookup-settings-dialog.fxml}: where brief information about names is looked up.
 * Without an API key it is Wikipedia; with a key of the Claude API a language model answers.
 */
public class LookupSettingsDialogController extends DialogController {

    private static final String TEST_TERM = "Adenovirus";

    @FXML
    private MFXPasswordField keyField;
    @FXML
    private MFXButton testButton;
    @FXML
    private MFXProgressSpinner spinner;
    @FXML
    private Label resultLabel;
    @FXML
    private Label storageHintLabel;

    private AppContext context;

    @FXML
    private void initialize() {
        setBusy(false);
        showMessage(resultLabel, null, false);
    }

    void configure(AppContext context) {
        this.context = context;
        String key = context.getApiKey();
        keyField.setText(key == null ? "" : key);
        Path database = context.annotations().getDatabaseFile();
        storageHintLabel.setText("Klíč se ukládá nešifrovaně do databáze programu"
                + (database == null ? "" : " (" + database + ")") + ". Prázdné pole znamená jen Wikipedii.");
    }

    private void setBusy(boolean busy) {
        spinner.setVisible(busy);
        spinner.setManaged(busy);
        testButton.setDisable(busy);
    }

    /**
     * Sends one real (paid) question with the entered key, so that the user sees whether it works.
     */
    @FXML
    private void onTest() {
        String key = keyField.getText() == null ? "" : keyField.getText().strip();
        if (key.isEmpty()) {
            showMessage(resultLabel, "Nejprve vložte API klíč.", true);
            return;
        }
        List<String> categories = context.annotations().getCategories().stream().map(Category::name).toList();
        Task<Optional<InfoResult>> task = new Task<>() {
            @Override
            protected Optional<InfoResult> call() throws Exception {
                return new ClaudeInfoProvider(key).lookup(TEST_TERM, categories);
            }
        };
        task.setOnSucceeded(event -> {
            setBusy(false);
            String answer = task.getValue().map(InfoResult::summary).orElse("(model název nepoznal)");
            showMessage(resultLabel, "Klíč funguje. Odpověď na „" + TEST_TERM + "“: " + answer, false);
            // good news is not a warning
            resultLabel.getStyleClass().remove("warning-label");
        });
        task.setOnFailed(event -> {
            setBusy(false);
            Throwable error = task.getException();
            showMessage(resultLabel, "Zkouška se nezdařila: " + (error == null || error.getMessage() == null
                    ? "neznámá chyba" : error.getMessage()), true);
        });
        setBusy(true);
        showMessage(resultLabel, null, false);
        Thread thread = new Thread(task, "api-key-test");
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    private void onConfirm() {
        context.applyApiKey(keyField.getText());
        confirm();
    }

    @Override
    protected void onDefaultAction() {
        onConfirm();
    }

    @Override
    protected Node getInitialFocus() {
        return keyField;
    }
}
