package poker.server.ui;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.net.URL;

/**
JavaFX entry point of the server program/ DEALERED
it only loads the window; everything else is done by ServerController and the worker threads

!! run with:  mvn -pl poker-server javafx:run !!
 */
public class ServerApp extends Application {
    private ServerController controller;

    @Override
    public void start(Stage stage) throws IOException {
        URL fxml = ServerApp.class.getResource("/poker/server/fxml/server.fxml");
        if (fxml == null) {
            throw new IllegalStateException("Missing FXML file: server.fxml");
        }
        FXMLLoader loader = new FXMLLoader(fxml);
        Parent root = loader.load();
        controller = loader.getController();

        Scene scene = new Scene(root, 940, 620);
        scene.getStylesheets().add(ServerApp.class.getResource("/poker/server/css/server.css").toExternalForm());
        stage.setTitle("3-Card Poker Server (dealerd)");
        stage.setScene(scene);
        stage.show();
    }

    // closing the window must also close the port and every client connection
    @Override
    public void stop() {
        if (controller != null) {
            controller.shutdown();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
