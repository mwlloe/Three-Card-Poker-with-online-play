package poker.controller;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import poker.client.model.ClientPhase;
import poker.client.model.GameStateModel;
import poker.client.net.NetworkService;
import poker.protocol.Protocol;
import poker.ui.ScreenNavigator;
import poker.ui.Theme;

/**
controller for connect.fxml; screen 1
it replaces the old WelcomeController: the theme box, reduce-motion box, how-to-play and exit buttons are kept, and "Start Game" became "Connect"
it never opens a socket itself, it only calls navigator.connect(), which returns at once
 */
public class ConnectController {
    private final ScreenNavigator navigator;
    private final GameStateModel model;

    @FXML private TextField hostField, portField, nameField;
    @FXML private Label hostError, portError, nameError;
    @FXML private Button connectButton;
    @FXML private Label statusLabel, errorLabel;
    @FXML private ComboBox<Theme> themeBox;
    @FXML private CheckBox reduceMotionBox;

    private boolean inputValid;
    // kept in a field: the model only holds a weak reference to it, so it must not be garbo (grabage) collected
    private final InvalidationListener modelListener = obs -> refresh();

    public ConnectController(ScreenNavigator navigator, GameStateModel model, NetworkService network) {
        this.navigator = navigator;
        this.model = model;
    }

    @FXML
    private void initialize() {
        connectButton.setDefaultButton(true);      // Enter = Connect

        hostField.setText(model.getLastHost());         // after a failure or a lost connection the old values come back
        portField.setText(String.valueOf(model.getLastPort()));
        nameField.setText(model.getLastName());

        themeBox.getItems().setAll(Theme.values());
        themeBox.setValue(navigator.getTheme());
        reduceMotionBox.setSelected(navigator.isReduceMotion());
        // a value listener (not onAction) so it fires for clicks andd for code that sets the value
        themeBox.valueProperty().addListener((obs, oldTheme, newTheme) -> {
            if (newTheme != null) {
                navigator.setTheme(newTheme);
            }
        });

        InvalidationListener inputListener = obs -> refresh();
        hostField.textProperty().addListener(inputListener);
        portField.textProperty().addListener(inputListener);
        nameField.textProperty().addListener(inputListener);

        InvalidationListener weak = new WeakInvalidationListener(modelListener);
        model.phaseProperty().addListener(weak);
        model.connectionStatusProperty().addListener(weak);
        model.errorMessageProperty().addListener(weak);

        refresh();
    }

    // ================================================================== button handlers
    @FXML
    private void onConnect() {
        if (model.getPhase() == ClientPhase.CONNECTING) {
            navigator.disconnect();          // the button says "CANCEL" while connecting
            return;
        }
        if (!inputValid) {
            return;
        }
        navigator.connect(hostField.getText().trim(), Integer.parseInt(portField.getText().trim()),
                nameField.getText().trim());
    }

    @FXML
    private void onRules() {
        navigator.show(ScreenNavigator.Screen.RULES);
    }

    @FXML
    private void onExit() {
        Platform.exit();
    }

    @FXML
    private void onReduceMotionChanged() {
        navigator.setReduceMotion(reduceMotionBox.isSelected());
    }

    // ================================================================== keeping the screen in sync
    // error prevention: the Connect button stays disabled until all three fields are valid
    private void refresh() {
        boolean hostOk = !hostField.getText().isBlank();
        boolean portOk = isValidPort(portField.getText());
        boolean nameOk = nameField.getText().trim().matches(Protocol.NAME_REGEX);
        inputValid = hostOk && portOk && nameOk;

        show(hostError, !hostOk, "Enter a host name or an IP address");
        show(portError, !portOk, "Port must be a number from " + Protocol.MIN_PORT + " to " + Protocol.MAX_PORT);
        // an empty name is not an error yet, but a name with bad characters is
        show(nameError, !nameOk && !nameField.getText().isEmpty(), "Name must be 1-16 letters, digits or _");

        ClientPhase phase = model.getPhase();
        boolean connecting = phase == ClientPhase.CONNECTING;
        boolean failed = "CLOSED".equals(model.getConnectionStatus()) && !model.getErrorMessage().isEmpty();

        hostField.setDisable(connecting);
        portField.setDisable(connecting);
        nameField.setDisable(connecting);
        connectButton.setText(connecting ? "CANCEL" : (failed ? "RETRY" : "CONNECT"));
        connectButton.setDisable(!connecting && !inputValid);

        String status = model.getConnectionStatus();
        statusLabel.setText("● Status: " + status + "  " + switch (status) {
            case "IDLE" -> "(no socket open)";
            case "SYN_SENT" -> "(connecting...)";
            case "ESTABLISHED" -> "(connected)";
            default -> "(closed)";
        });
        statusLabel.getStyleClass().removeAll("status-ok", "status-bad", "status-idle");
        statusLabel.getStyleClass().add(switch (status) {
            case "ESTABLISHED" -> "status-ok";
            case "CLOSED" -> "status-bad";
            default -> "status-idle";
        });

        boolean hasError = !model.getErrorMessage().isEmpty();
        errorLabel.setText(model.getErrorMessage());
        errorLabel.setVisible(hasError);
        errorLabel.setManaged(hasError);
    }

    private static boolean isValidPort(String text) {
        try {
            int port = Integer.parseInt(text.trim());
            return port >= Protocol.MIN_PORT && port <= Protocol.MAX_PORT;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static void show(Label label, boolean visible, String text) {
        label.setText(text);
        label.setVisible(visible);
        label.setManaged(visible);
    }
}
