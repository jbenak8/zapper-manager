package cz.jbenak.zapperdbmanager.ui;

import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Opens the modal dialogs of the application. Every dialog is defined by its own FXML file whose root is the
 * whole dialog "card" including the title and the buttons, so it can be edited in Scene Builder.
 */
public final class Dialogs {

    /** Visual flavour of a message. */
    public enum Kind {
        INFO, WARNING, DANGER
    }

    /**
     * Button of a message dialog.
     *
     * @param id         value returned when the button is chosen
     * @param text       caption
     * @param styleClass CSS class added to the button, e.g. {@code btn-primary}
     */
    public record Choice(String id, String text, String styleClass) {
    }

    private static final String STYLESHEET = "/cz/jbenak/zapperdbmanager/css/app.css";
    /** Transparent space around the dialog card reserved for its shadow. */
    private static final double SHADOW_SPACE = 36;

    private Dialogs() {
    }

    /**
     * Loads the FXML, lets the caller configure the controller and shows the dialog until it is closed.
     *
     * @param owner     window over which the dialog is centred
     * @param fxml      name of the FXML file placed next to the controllers
     * @param configure prepares the controller before the dialog is shown
     * @return controller of the closed dialog, see {@link DialogController#isConfirmed()}
     */
    public static <C extends DialogController> C open(Window owner, String fxml, Consumer<C> configure) {
        FXMLLoader loader = new FXMLLoader(Dialogs.class.getResource(fxml));
        Region card;
        try {
            card = loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("Dialog " + fxml + " cannot be loaded", e);
        }
        C controller = loader.getController();

        Stage stage = new Stage(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        } else {
            stage.initModality(Modality.APPLICATION_MODAL);
        }
        StackPane backdrop = new StackPane(card);
        backdrop.setPadding(new Insets(SHADOW_SPACE));
        backdrop.setStyle("-fx-background-color: transparent;");
        Scene scene = new Scene(backdrop, Color.TRANSPARENT);
        scene.getStylesheets().add(Dialogs.class.getResource(STYLESHEET).toExternalForm());
        stage.setScene(scene);
        controller.attach(stage);

        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                event.consume();
                controller.onCancel();
            }
        });
        scene.addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                event.consume();
                if (scene.getFocusOwner() instanceof ButtonBase button) {
                    button.fire();
                } else {
                    controller.onDefaultAction();
                }
            }
        });
        makeDraggable(card.lookup(".dialog-header"), stage);

        configure.accept(controller);
        stage.setOnShown(event -> {
            // wrapped texts get their real height only once the styles are applied
            stage.sizeToScene();
            if (owner != null) {
                stage.setX(owner.getX() + (owner.getWidth() - stage.getWidth()) / 2);
                stage.setY(owner.getY() + (owner.getHeight() - stage.getHeight()) / 2);
            }
            Node focus = controller.getInitialFocus();
            if (focus != null) {
                focus.requestFocus();
            }
        });
        stage.showAndWait();
        return controller;
    }

    private static void makeDraggable(Node handle, Stage stage) {
        if (handle == null) {
            return;
        }
        double[] offset = new double[2];
        handle.setOnMousePressed(event -> {
            offset[0] = event.getScreenX() - stage.getX();
            offset[1] = event.getScreenY() - stage.getY();
        });
        handle.setOnMouseDragged(event -> {
            stage.setX(event.getScreenX() - offset[0]);
            stage.setY(event.getScreenY() - offset[1]);
        });
    }

    // ------------------------------------------------------------------------------------------------ messages

    /**
     * Shows a message with the given buttons.
     *
     * @param details optional list of lines shown below the message, may be {@code null}
     * @param choices buttons from left to right; the last one is the default button
     * @return id of the chosen button or {@code null} when the dialog was dismissed
     */
    public static String choose(Window owner, Kind kind, String title, String message, List<String> details,
                                List<Choice> choices) {
        MessageDialogController controller = open(owner, "message-dialog.fxml",
                (MessageDialogController c) -> c.configure(kind, title, message, details, choices));
        return controller.getResult();
    }

    public static boolean confirm(Window owner, Kind kind, String title, String message, String confirmText) {
        String style = kind == Kind.DANGER ? "btn-danger" : "btn-primary";
        return "ok".equals(choose(owner, kind, title, message, null, List.of(
                new Choice("cancel", "Zrušit", "btn-outline"),
                new Choice("ok", confirmText, style))));
    }

    public static void inform(Window owner, Kind kind, String title, String message) {
        showDetails(owner, kind, title, message, null);
    }

    public static void showDetails(Window owner, Kind kind, String title, String message, List<String> details) {
        choose(owner, kind, title, message, details, List.of(new Choice("ok", "Rozumím", "btn-primary")));
    }

    /**
     * Asks for a name.
     *
     * @param validator returns an error message for an unacceptable value or {@code null}
     * @return entered name, empty when the dialog was cancelled
     */
    public static Optional<String> promptName(Window owner, String title, String subtitle, String fieldLabel,
                                              String initialValue, String confirmText,
                                              UnaryOperator<String> validator) {
        NameDialogController controller = open(owner, "name-dialog.fxml", (NameDialogController c) ->
                c.configure(title, subtitle, fieldLabel, initialValue, confirmText, validator));
        return controller.isConfirmed() ? Optional.of(controller.getValue()) : Optional.empty();
    }
}
