package poker.controller;

import javafx.fxml.FXML;
import poker.client.model.GameStateModel;
import poker.client.net.NetworkService;
import poker.ui.ScreenNavigator;

// controller for rules.fxml
public class RulesController {
    private final ScreenNavigator navigator;

    // constructor takes navigator, model, network, like every other controller
    public RulesController(ScreenNavigator navigator, GameStateModel model, NetworkService network) {
        this.navigator = navigator;
    }

    @FXML
    private void onBack() {
        navigator.show(ScreenNavigator.Screen.CONNECT);      // old welcome screen is now the connect screen
    }
}
