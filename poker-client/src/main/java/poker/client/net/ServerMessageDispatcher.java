package poker.client.net;

import javafx.application.Platform;
import poker.client.model.GameStateModel;
import poker.protocol.Message;

/**
the NetworkService calls these methods on a worker thread. every one of them only schedules the real work with Platform.runLater(),
so the model is changed on the JavaFX Application Thread
 */
public class ServerMessageDispatcher implements NetworkListener {
    private final GameStateModel model;

    public ServerMessageDispatcher(GameStateModel model) {
        this.model = model;
    }

    @Override
    public void onConnectFailed(String reason) {
        Platform.runLater(() -> model.connectFailed(reason));
    }

    @Override
    public void onMessage(Message message) {
        Platform.runLater(() -> {
            model.logTraffic("< " + message.toWire());
            model.apply(message);
        });
    }

    @Override
    public void onDisconnected(String reason) {
        Platform.runLater(() -> model.connectionLost(reason));
    }
}
