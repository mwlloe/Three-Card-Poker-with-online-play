package poker.server.ui;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import poker.protocol.Protocol;
import poker.server.ServerEventListener;
import poker.server.game.GameCoordinator;
import poker.server.net.PokerServer;
import poker.server.registry.ClientInfo;
import poker.server.registry.ClientRegistry;

import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
controller for server.fxml

thread rules for this class:
   - the @FXML methods and everything that touches a control run on the JavaFX thread only
   - the ServerEventListener methods are called by worker threads
     Platform.runLater() before it touches the list or the text areas
   - start/stop open and close sockets. the result comes back to the window through Platform.runLater() as well
 */
public class ServerController implements ServerEventListener {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_LOG_CHARS = 200_000;

    @FXML private TextField portField;
    @FXML private Button startStopButton;
    @FXML private Label statusLabel, listeningLabel, countLabel;
    @FXML private ListView<ClientInfo> clientList;
    @FXML private TextArea activityArea, errorArea;

    // items is only touched on the JavaFX thread, the registry is the thread safe copy of the truth
    private final ObservableList<ClientInfo> items = FXCollections.observableArrayList();
    private final ExecutorService lifecycle = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "server-lifecycle");
        t.setDaemon(true);
        return t;
    });

    private PokerServer server;
    private ClientRegistry registry;
    private boolean running;

    @FXML
    private void initialize() {
        clientList.setItems(items);
        showStopped();
    }

    // ================================================================== start / stop button
    @FXML
    private void onStartStop() {
        if (running) {
            stopServer();
        } else {
            startServer();
        }
    }

    private void startServer() {
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            onError("the port must be a whole number, but was '" + portField.getText() + "'");
            return;
        }
        if (port < Protocol.MIN_PORT || port > Protocol.MAX_PORT) {
            onError("the port must be between " + Protocol.MIN_PORT + " and " + Protocol.MAX_PORT);
            return;
        }

        startStopButton.setDisable(true);    // no double clicks while the worker is busy
        statusLabel.setText("STARTING");
        registry = new ClientRegistry();     // new registry & ids for every run
        PokerServer newServer = new PokerServer(registry, new GameCoordinator(this), this);
        lifecycle.execute(() -> {           // bind the port
            try {
                newServer.start(port);
                Platform.runLater(() -> {
                    server = newServer;
                    showRunning(port);
                });
            } catch (IOException | RuntimeException e) {
                Platform.runLater(() -> {
                    onError("could not start on port " + port + ": " + e.getMessage());
                    showStopped();
                });
            }
        });
    }

    private void stopServer() {
        startStopButton.setDisable(true);
        statusLabel.setText("STOPPING");
        PokerServer toStop = server;
        lifecycle.execute(() -> {    // worker thread: close the sockets
            if (toStop != null) {
                toStop.stop();
            }
            Platform.runLater(() -> {
                items.clear();
                showStopped();
            });
        });
    }

    // called from ServerApp.stop() when the window is closed
    public void shutdown() {
        if (server != null) {
            server.stop();
        }
        lifecycle.shutdownNow();
    }

    private void showRunning(int port) {
        running = true;
        statusLabel.setText("RUNNING");
        statusLabel.getStyleClass().setAll("status-running");
        listeningLabel.setText("Listening port: " + port);
        startStopButton.setText("STOP SERVER");
        startStopButton.setDisable(false);
        portField.setDisable(true);
        refreshCount();
    }

    private void showStopped() {
        running = false;
        statusLabel.setText("STOPPED");
        statusLabel.getStyleClass().setAll("status-stopped");
        listeningLabel.setText("Listening port: -");
        startStopButton.setText("START SERVER");
        startStopButton.setDisable(false);
        portField.setDisable(false);
        refreshCount();
    }

    private void refreshCount() {
        countLabel.setText("Connected clients: " + items.size());
    }

    // ================================================================== ServerEventListener (worker threads!)
    @Override
    public void onClientJoined(ClientInfo client) {
        Platform.runLater(() -> {
            items.add(client);
            refreshCount();
        });
    }

    @Override
    public void onClientLeft(ClientInfo client) {
        Platform.runLater(() -> {
            items.removeIf(c -> c.getId() == client.getId());
            refreshCount();
        });
    }

    // the ClientInfo object is the same one, but its fields changed, so replace it to make the row redraw
    @Override
    public void onClientUpdated(ClientInfo client) {
        Platform.runLater(() -> {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).getId() == client.getId()) {
                    items.set(i, client);
                    return;
                }
            }
        });
    }

    @Override
    public void onGameEvent(String text) {
        Platform.runLater(() -> append(activityArea, "INFO ", text));
    }

    // errors are shown in the Errors tab and also in the activity log
    @Override
    public void onError(String text) {
        Platform.runLater(() -> {
            append(errorArea, "ERROR", text);
            append(activityArea, "ERROR", text);
        });
    }

    // syslog style line: [12:03:44] INFO  client 101 (alex) joined
    private void append(TextArea area, String level, String text) {
        if (area.getLength() > MAX_LOG_CHARS) {
            area.deleteText(0, MAX_LOG_CHARS / 2);  // keep the log from growing without limit
        }
        area.appendText("[" + LocalTime.now().format(CLOCK) + "] " + level + " " + text + "\n");
    }
}
