package cz.jbenak.zapperdbmanager;

import cz.jbenak.zapperdbmanager.ui.MainController;
import io.github.palexdev.materialfx.theming.JavaFXThemes;
import io.github.palexdev.materialfx.theming.MaterialFXStylesheets;
import io.github.palexdev.materialfx.theming.UserAgentBuilder;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.stage.Stage;

import java.io.IOException;

/**
 * Entry point of the application. Files and folders passed as program arguments are opened at start.
 */
public class ZapperDbManagerApp extends Application {

    public static final String TITLE = "Zapper DB Manager";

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
        stage.setMinWidth(1040);
        stage.setMinHeight(620);
        stage.getIcons().addAll(createIcon(32), createIcon(64), createIcon(256));
        controller.attach(stage, getParameters().getUnnamed());
        stage.show();
    }

    /**
     * Draws the application icon: a white sine wave on a rounded indigo square.
     */
    private static Image createIcon(int size) {
        Canvas canvas = new Canvas(size, size);
        GraphicsContext graphics = canvas.getGraphicsContext2D();
        graphics.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#6570E8")), new Stop(1, Color.web("#3E49B8"))));
        graphics.fillRoundRect(0, 0, size, size, size * 0.46, size * 0.46);
        graphics.setStroke(Color.WHITE);
        graphics.setLineWidth(Math.max(2, size * 0.085));
        graphics.setLineCap(StrokeLineCap.ROUND);
        graphics.setLineJoin(StrokeLineJoin.ROUND);
        double left = size * 0.2;
        double width = size * 0.6;
        double middle = size / 2.0;
        double amplitude = size * 0.2;
        graphics.beginPath();
        int steps = 48;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = left + t * width;
            double y = middle - Math.sin(t * 2 * Math.PI) * amplitude;
            if (i == 0) {
                graphics.moveTo(x, y);
            } else {
                graphics.lineTo(x, y);
            }
        }
        graphics.stroke();
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        return canvas.snapshot(parameters, null);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
