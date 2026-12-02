package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.document.EtdflDocument;
import cz.jbenak.zapperdbmanager.model.etdfl.Group;
import cz.jbenak.zapperdbmanager.service.Formats;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.List;

/**
 * Controller of {@code add-to-catalog-dialog.fxml}: chooses the catalog and the placement of the blocks
 * which are being taken over.
 */
public class AddToCatalogDialogController extends DialogController {

    @FXML
    private Label summaryLabel;
    @FXML
    private ComboBox<EtdflDocument> catalogCombo;
    @FXML
    private RadioButton keepGroupsRadio;
    @FXML
    private RadioButton singleGroupRadio;
    @FXML
    private ComboBox<String> groupCombo;
    @FXML
    private Label messageLabel;

    private AppContext context;
    private List<Group> blocks = List.of();

    @FXML
    private void initialize() {
        showMessage(messageLabel, null, true);
        catalogCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(EtdflDocument catalog) {
                if (catalog == null) {
                    return "";
                }
                return catalog.getPath() == null ? catalog.getName() + "  (nový, zatím neuložený)" : catalog.getName();
            }

            @Override
            public EtdflDocument fromString(String text) {
                return null;
            }
        });
        catalogCombo.valueProperty().addListener((observable, oldValue, newValue) -> updateGroups());
        groupCombo.disableProperty().bind(singleGroupRadio.selectedProperty().not());
        singleGroupRadio.selectedProperty().addListener((observable, oldValue, newValue) -> {
            if (!singleGroupRadio.isSelected()) {
                return;
            }
            if (groupCombo.getEditor().getText().isBlank() && !blocks.isEmpty()) {
                groupCombo.getEditor().setText(blocks.get(0).getName());
            }
            groupCombo.requestFocus();
        });
    }

    void configure(AppContext context, List<Group> blocks) {
        this.context = context;
        this.blocks = blocks;
        int items = 0;
        for (Group block : blocks) {
            items += block.getPathogens().size();
        }
        summaryLabel.setText("Přebírá se: " + Formats.plural(blocks.size(), "skupina", "skupiny", "skupin") + Formats.SEPARATOR
                + Formats.plural(items, "položka", "položky", "položek"));
        refreshCatalogs(context.workspace().getTargetCatalog());
    }

    private void refreshCatalogs(EtdflDocument selected) {
        catalogCombo.setItems(FXCollections.observableArrayList(context.workspace().getCatalogs()));
        int index = -1;
        for (int i = 0; i < catalogCombo.getItems().size(); i++) {
            if (catalogCombo.getItems().get(i) == selected) {
                index = i;
            }
        }
        if (index >= 0) {
            catalogCombo.getSelectionModel().select(index);
        } else {
            catalogCombo.getSelectionModel().clearSelection();
        }
        updateGroups();
    }

    private void updateGroups() {
        String typed = groupCombo.getEditor().getText();
        List<String> names = new ArrayList<>();
        EtdflDocument catalog = getCatalog();
        if (catalog != null) {
            for (Group group : catalog.getGroups()) {
                if (group.getName() != null && !names.contains(group.getName())) {
                    names.add(group.getName());
                }
            }
        }
        groupCombo.setItems(FXCollections.observableArrayList(names));
        groupCombo.getEditor().setText(typed);
    }

    /**
     * @return chosen catalog.
     */
    EtdflDocument getCatalog() {
        int index = catalogCombo.getSelectionModel().getSelectedIndex();
        return index >= 0 ? catalogCombo.getItems().get(index) : null;
    }

    /**
     * @return name of the single target group or {@code null} when the original groups are kept.
     */
    String getTargetGroupName() {
        return singleGroupRadio.isSelected() ? groupCombo.getEditor().getText().strip() : null;
    }

    @FXML
    private void onNewCatalog() {
        EtdflDocument catalog = context.promptNewCatalog(getStage());
        if (catalog != null) {
            refreshCatalogs(catalog);
            showMessage(messageLabel, null, true);
        }
    }

    @FXML
    private void onConfirm() {
        if (getCatalog() == null) {
            showMessage(messageLabel, "Vyberte cílový katalog nebo vytvořte nový.", true);
            return;
        }
        if (singleGroupRadio.isSelected()) {
            String error = Validators.groupName(groupCombo.getEditor().getText());
            if (error != null) {
                showMessage(messageLabel, error, true);
                return;
            }
        }
        confirm();
    }

    @Override
    protected void onDefaultAction() {
        onConfirm();
    }

    @Override
    protected Node getInitialFocus() {
        return catalogCombo;
    }
}
