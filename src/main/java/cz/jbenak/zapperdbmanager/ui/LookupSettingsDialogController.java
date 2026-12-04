package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.service.InfoProvider;
import cz.jbenak.zapperdbmanager.service.InfoProvider.InfoResult;
import cz.jbenak.zapperdbmanager.service.LookupService;
import cz.jbenak.zapperdbmanager.service.LookupSettings;
import cz.jbenak.zapperdbmanager.store.Category;
import io.github.palexdev.materialfx.controls.MFXButton;
import io.github.palexdev.materialfx.controls.MFXPasswordField;
import io.github.palexdev.materialfx.controls.MFXProgressSpinner;
import io.github.palexdev.materialfx.controls.MFXTextField;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Controller of {@code lookup-settings-dialog.fxml}: which service brief information about names is looked up
 * with. Wikipedia needs nothing; the language models need an API key of the user, most of them offer a free
 * level.
 */
public class LookupSettingsDialogController extends DialogController {

    private static final String TEST_TERM = "Adenovirus";

    @FXML
    private ComboBox<LookupService> serviceCombo;
    @FXML
    private Label descriptionLabel;
    @FXML
    private VBox keyBox;
    @FXML
    private MFXPasswordField keyField;
    @FXML
    private Hyperlink keyLink;
    @FXML
    private MFXTextField modelField;
    @FXML
    private Label storageHintLabel;
    @FXML
    private MFXButton testButton;
    @FXML
    private MFXProgressSpinner spinner;
    @FXML
    private Label resultLabel;

    /** What the user typed for every service, so that switching between services loses nothing. */
    private final Map<LookupService, String> keys = new EnumMap<>(LookupService.class);
    private final Map<LookupService, String> models = new EnumMap<>(LookupService.class);
    private AppContext context;
    private LookupService shown;

    @FXML
    private void initialize() {
        setBusy(false);
        showMessage(resultLabel, null, false);
        serviceCombo.getItems().setAll(LookupService.values());
        serviceCombo.valueProperty().addListener((observable, previous, service) -> show(service));
    }

    void configure(AppContext context) {
        this.context = context;
        LookupSettings settings = context.lookupSettings();
        for (LookupService service : LookupService.values()) {
            String key = settings.apiKey(service);
            keys.put(service, key == null ? "" : key);
            models.put(service, settings.model(service));
        }
        Path database = context.annotations().getDatabaseFile();
        storageHintLabel.setText("Klíč se ukládá nešifrovaně do databáze programu"
                + (database == null ? "" : " (" + database + ")")
                + ". Službě se odesílá jen název řádku a seznam kategorií.");
        serviceCombo.setValue(settings.service());
    }

    /**
     * Shows the description, key and model of the chosen service.
     */
    private void show(LookupService service) {
        remember();
        shown = service;
        descriptionLabel.setText(service.getDescription()
                + (service.needsKey() ? " Když model neodpoví, použije se Wikipedie." : ""));
        keyBox.setVisible(service.needsKey());
        keyBox.setManaged(service.needsKey());
        keyField.setText(keys.get(service));
        keyLink.setText(service.needsKey() ? "Vytvořit klíč: " + service.getKeyPage() : "");
        String model = models.get(service);
        modelField.setText(model == null ? "" : model);
        modelField.setDisable(!service.hasModelChoice());
        showMessage(resultLabel, null, false);
        fitToContent();
    }

    /**
     * Keeps what is typed in the fields of the service shown so far.
     */
    private void remember() {
        if (shown != null && shown.needsKey()) {
            keys.put(shown, text(keyField.getText()));
            models.put(shown, shown.modelOrDefault(modelField.getText()));
        }
    }

    private static String text(String value) {
        return value == null ? "" : value.strip();
    }

    private void setBusy(boolean busy) {
        spinner.setVisible(busy);
        spinner.setManaged(busy);
        testButton.setDisable(busy);
    }

    @FXML
    private void onOpenKeyPage() {
        context.browse(shown.getKeyPage());
    }

    /**
     * Sends one real question with the entered key, so that the user sees whether the service works.
     */
    @FXML
    private void onTest() {
        remember();
        InfoProvider provider = shown.createProvider(keys.get(shown), models.get(shown));
        if (provider == null) {
            showMessage(resultLabel, "Nejprve vložte API klíč.", true);
            return;
        }
        List<String> categories = context.annotations().getCategories().stream().map(Category::name).toList();
        Task<Optional<InfoResult>> task = new Task<>() {
            @Override
            protected Optional<InfoResult> call() throws Exception {
                return provider.lookup(TEST_TERM, categories);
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
        Thread thread = new Thread(task, "lookup-service-test");
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    private void onConfirm() {
        remember();
        context.applyLookup(shown, keys.get(shown), models.get(shown));
        confirm();
    }

    @Override
    protected void onDefaultAction() {
        onConfirm();
    }

    @Override
    protected Node getInitialFocus() {
        return serviceCombo;
    }
}
