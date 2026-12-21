package poker.ui;

import javafx.application.Application;
import javafx.stage.Stage;
import poker.client.model.GameStateModel;
import poker.client.net.NetworkService;
import poker.client.net.ServerMessageDispatcher;
import poker.client.net.SocketNetworkService;

// composition root: creates the shared objects and shows the first screen
// some changes: instead of one GameService it creates the model, the network service and the dispatcher 
// that connects them, and then shows the Connect screen
public class PokerClientApp extends Application {
    private NetworkService network;

    @Override
    public void start(Stage stage) {
        GameStateModel model = new GameStateModel();
        network = new SocketNetworkService();
        network.setListener(new ServerMessageDispatcher(model)); // worker threads -> JavaFX thread
        ScreenNavigator navigator = new ScreenNavigator(stage, model, network);

        stage.setTitle("3-Card Poker");
        navigator.show(ScreenNavigator.Screen.CONNECT);
        stage.show();
    }

    // closing the window: say goodbye to the server and stop the worker threads
    @Override
    public void stop() {
        if (network != null) {
            network.disconnect();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
//(run with:  mvn -pl poker-client javafx:run)
