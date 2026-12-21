package poker.ui;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.stage.Stage;
import poker.client.model.ClientPhase;
import poker.client.model.GameStateModel;
import poker.client.net.NetworkService;
import poker.protocol.Message;
import poker.protocol.Protocol;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;

/**
 * the ONLY class that loads screens. controllers say "show RESULTS"; they never load each other
 * it also owns the settings that apply to every screen (theme, reduce motion) and gives every
 * controller the same GameService, so every controller needs a PUBLIC constructor (ScreenNavigator, GameService)

 * navigator now also decides which screen to show by watching the model's phase a server message changes the phase
 * on the JavaFX thread, the phase listener below reacts, and the right screen appears. a button click and a server message therefore use the same path
 * it is also the one place that talks to the NetworkService for the controllers
 */
public class ScreenNavigator {

    public enum Screen {
        CONNECT("connect.fxml"),   // replaces WELCOME (it connects instead of "start game")
        RULES("rules.fxml"),
        GAME("game.fxml"),
        RESULTS("results.fxml");

        private final String file;

        Screen(String file) { this.file = file; }

        public String getFile() { return file; }
    }

    private final Stage stage;
    private final GameStateModel model;
    private final NetworkService network;
    private Theme theme = Theme.CASINO;
    private boolean reduceMotion = false;
    private Screen current;

    public ScreenNavigator(Stage stage, GameStateModel model, NetworkService network) {
        this.stage = stage;
        this.model = model;
        this.network = network;
        model.phaseProperty().addListener((obs, oldPhase, newPhase) -> onPhaseChanged(newPhase));
    }

    public void show(Screen screen) {
        Parent root = load(screen);
        current = screen;
        Scene scene = stage.getScene();
        if (scene == null) {
            scene = new Scene(root, 1000, 760);              // 60 px taller than before to fit the protocol strip
            scene.getStylesheets().add(theme.getStylesheetUrl());
            stage.setScene(scene);
        } else {
            scene.setRoot(root);
        }
        if (!reduceMotion) {
            root.setOpacity(0);                          // A4: the new screen fades in
            Animations.fade(root, 0, 1, 250).play();
        }
    }

    private Parent load(Screen screen) {
        URL url = ScreenNavigator.class.getResource("/poker/fxml/" + screen.getFile());
        if (url == null) {
            throw new IllegalStateException("Missing FXML file: " + screen.getFile());
        }
        FXMLLoader loader = new FXMLLoader(url);
        loader.setControllerFactory(this::createController);
        try {
            return loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load " + screen.getFile(), e);
        }
    }

    private Object createController(Class<?> type) {
        try {
            // controllers now get navigator, model, network instead of navigator, service
            return type.getConstructor(ScreenNavigator.class, GameStateModel.class, NetworkService.class)
                    .newInstance(this, model, network);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(type.getName()
                    + " needs a public constructor (ScreenNavigator, GameStateModel, NetworkService)", e);
        }
    }

    // ------------------------------------------------------------------ screen changes driven by the model
    // always runs on the JavaFX thread, because the model is only changed there
    private void onPhaseChanged(ClientPhase phase) {
        switch (phase) {
            case AWAITING_BET, AWAITING_DECISION -> {
                if (current != Screen.GAME) {
                    show(Screen.GAME);
                }
            }
            case ROUND_OVER -> {
                if (current != Screen.RESULTS) {
                    show(Screen.RESULTS);
                }
            }
            case DISCONNECTED -> {
                if (model.isConnectionLost()) {
                    showConnectionLostDialog();
                } else if (current != Screen.CONNECT && current != Screen.RULES) {
                    show(Screen.CONNECT);
                }
            }
            case CONNECTING, WAITING_FOR_SERVER -> { }    // nothing changes on screen while we wait
        }
    }

    // wireframe A2: a modal dialog on top of the current screen. no action can be sent to a dead socket
    private void showConnectionLostDialog() {
        ButtonType reconnect = new ButtonType("Reconnect", ButtonBar.ButtonData.OK_DONE);
        ButtonType back = new ButtonType("Back to Connect", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert dialog = new Alert(Alert.AlertType.NONE,
                model.getErrorMessage() + "\n\nThe server session for \"" + model.getLastName()
                        + "\" has ended and this round is discarded.\nReconnecting opens a NEW session: winnings reset to $0.",
                reconnect, back);
        dialog.setTitle("Connection lost");
        dialog.setHeaderText("CONNECTION LOST");
        dialog.getDialogPane().setId("lostDialog");
        dialog.getDialogPane().getStylesheets().setAll(theme.getStylesheetUrl());
        if (stage.getScene() != null && stage.getScene().getWindow() != null) {
            dialog.initOwner(stage);
        }
        // show() does not block, so this method returns at once and the JavaFX thread stays free
        dialog.setOnHidden(e -> {
            model.acknowledgeLoss();
            if (dialog.getResult() == reconnect) {
                show(Screen.CONNECT);
                connect(model.getLastHost(), model.getLastPort(), model.getLastName());
            } else {
                show(Screen.CONNECT);
            }
        });
        dialog.show();
    }

    // ------------------------------------------------------------------ actions for the controllers
    // starts a connection. returns immediately, the answer arrives as messages and changes the model phase
    public void connect(String host, int port, String name) {
        model.beginConnecting(host, port, name);
        network.connect(host, port, name);
    }

    // sends a request to the server and locks the controls until the reply arrives
    public void request(Message message) {
        model.logTraffic("> " + message.toWire());
        model.waitForServer();
        network.send(message);
    }

    // user chose to leave or to cancel a connect attempt
    public void disconnect() {
        if (model.getPhase() != ClientPhase.CONNECTING) {
            model.logTraffic("> " + Protocol.QUIT);
        }
        network.disconnect();
        model.userDisconnected();
    }

    // ------------------------------------------------------------------ shared settings
    public Theme getTheme() { return theme; }

    public void setTheme(Theme theme) {
        this.theme = theme;
        Scene scene = stage.getScene();
        if (scene != null) {
            scene.getStylesheets().setAll(theme.getStylesheetUrl());
        }
    }

    public boolean isReduceMotion() { return reduceMotion; }

    public void setReduceMotion(boolean reduceMotion) { this.reduceMotion = reduceMotion; }
}
