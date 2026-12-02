package cz.jbenak.zapperdbmanager.ui;

import io.github.palexdev.materialfx.controls.MFXButton;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.List;

/**
 * Controller of {@code message-dialog.fxml}: a message, an optional list of details and a row of buttons.
 */
public class MessageDialogController extends DialogController {

    @FXML
    private StackPane iconPane;
    @FXML
    private FontIcon icon;
    @FXML
    private Label titleLabel;
    @FXML
    private Label messageLabel;
    @FXML
    private ListView<String> detailsList;
    @FXML
    private HBox buttonBar;

    private String result;
    private MFXButton defaultButton;

    void configure(Dialogs.Kind kind, String title, String message, List<String> details,
                   List<Dialogs.Choice> choices) {
        titleLabel.setText(title);
        messageLabel.setText(message);
        boolean hasMessage = message != null && !message.isBlank();
        messageLabel.setVisible(hasMessage);
        messageLabel.setManaged(hasMessage);

        iconPane.getStyleClass().removeAll("dialog-icon-info", "dialog-icon-warning", "dialog-icon-danger");
        switch (kind) {
            case INFO -> {
                iconPane.getStyleClass().add("dialog-icon-info");
                icon.setIconLiteral("mdi2i-information-outline");
            }
            case WARNING -> {
                iconPane.getStyleClass().add("dialog-icon-warning");
                icon.setIconLiteral("mdi2a-alert-outline");
            }
            case DANGER -> {
                iconPane.getStyleClass().add("dialog-icon-danger");
                icon.setIconLiteral("mdi2a-alert-circle-outline");
            }
        }

        boolean hasDetails = details != null && !details.isEmpty();
        detailsList.setVisible(hasDetails);
        detailsList.setManaged(hasDetails);
        if (hasDetails) {
            // long lines are wrapped to the width of the list instead of scrolling horizontally
            detailsList.setCellFactory(list -> {
                ListCell<String> cell = new ListCell<>() {
                    @Override
                    protected void updateItem(String line, boolean empty) {
                        super.updateItem(line, empty);
                        setText(empty ? null : line);
                    }
                };
                cell.setWrapText(true);
                cell.prefWidthProperty().bind(list.widthProperty().subtract(34));
                return cell;
            });
            detailsList.setItems(FXCollections.observableArrayList(details));
            detailsList.setPrefHeight(Math.min(300, 20 + details.size() * 48.0));
        }

        buttonBar.getChildren().clear();
        for (Dialogs.Choice choice : choices) {
            MFXButton button = new MFXButton(choice.text());
            button.getStyleClass().addAll("btn", choice.styleClass());
            button.setMinWidth(Region.USE_PREF_SIZE);
            button.setOnAction(event -> {
                result = choice.id();
                confirm();
            });
            buttonBar.getChildren().add(button);
            defaultButton = button;
        }
    }

    /**
     * @return id of the chosen button or {@code null} when the dialog was dismissed.
     */
    String getResult() {
        return isConfirmed() ? result : null;
    }

    @Override
    protected void onDefaultAction() {
        if (defaultButton != null) {
            defaultButton.fire();
        }
    }

    @Override
    protected Node getInitialFocus() {
        return defaultButton;
    }
}
