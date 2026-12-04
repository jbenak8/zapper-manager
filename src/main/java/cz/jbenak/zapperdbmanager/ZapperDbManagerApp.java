package cz.jbenak.zapperdbmanager;

import cz.jbenak.zapperdbmanager.ui.MainController;
import io.github.palexdev.materialfx.theming.JavaFXThemes;
import io.github.palexdev.materialfx.theming.MaterialFXStylesheets;
import io.github.palexdev.materialfx.theming.UserAgentBuilder;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Entry point of the application. Files and folders passed as program arguments are opened at start.
 */
public class ZapperDbManagerApp extends Application {

    public static final String TITLE = "Zapper DB Manager";
    private static final int[] ICON_SIZES = {16, 24, 32, 48, 64, 128, 256};

    @Override
    public void start(Stage stage) throws IOException {
        // MaterialFX controls are styled by a global user agent stylesheet built on top of the default JavaFX theme
        UserAgentBuilder.builder()
                .themes(JavaFXThemes.MODENA)
                .themes(MaterialFXStylesheets.forAssemble(false))
                .setDeploy(true)
                .setResolveAssets(true)
                .build()
                .setGlobal();

        FXMLLoader loader = new FXMLLoader(MainController.class.getResource("main-view.fxml"));
        Parent root = loader.load();
        MainController controller = loader.getController();

        Scene scene = new Scene(root);
        scene.getStylesheets().add(ZapperDbManagerApp.class.getResource("css/app.css").toExternalForm());
        stage.setScene(scene);
        stage.setTitle(TITLE);
        stage.setMinWidth(1180);
        stage.setMinHeight(620);
        stage.getIcons().addAll(loadIcons());
        controller.attach(stage, getParameters().getUnnamed(), address -> getHostServices().showDocument(address));
        stage.show();
    }

    /**
     * Loads the application icon in all available sizes; the window system picks the best one for the title bar,
     * the task bar and the task switcher. The files show the same logo as the header of the main window.
     */
    private static List<Image> loadIcons() {
        List<Image> icons = new ArrayList<>();
        for (int size : ICON_SIZES) {
            try (InputStream stream = ZapperDbManagerApp.class.getResourceAsStream("icons/app-" + size + ".png")) {
                if (stream != null) {
                    icons.add(new Image(stream));
                }
            } catch (IOException e) {
                // a missing icon size is not a reason to refuse to start
            }
        }
        return icons;
    }

    public static void main(String[] args) {
        launch(args);
    }
}
