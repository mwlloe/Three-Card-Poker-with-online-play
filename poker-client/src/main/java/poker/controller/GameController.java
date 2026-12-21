package poker.controller;

import javafx.animation.Animation;
import javafx.animation.ParallelTransition;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.fxml.FXML;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import poker.client.model.ClientPhase;
import poker.client.model.GameStateModel;
import poker.client.net.NetworkService;
import poker.protocol.Message;
import poker.protocol.Protocol;
import poker.ui.Animations;
import poker.ui.CardViews;
import poker.ui.Money;
import poker.ui.ScreenNavigator;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
controller for game.fxml; screen 2!
networking change: in project 2 this class called GameService and decided what happened. now it only reacts to clicks by SENDING a request (navigator.request)
and shows whatever the model says (the model is filled from the server's messages)

pattern:  click -> request -> (server replies) -> model changes -> refresh()
the one-player-per-client design also removed the second player panel from the old version
 */
public class GameController {
    // the same limits as the server. used only to stop typing mistakes early, the server checks them again
    private static final String WAGER_RULE = "$" + Protocol.MIN_WAGER + "-$" + Protocol.MAX_WAGER
            + " in $" + Protocol.WAGER_STEP + " steps";

    private final ScreenNavigator navigator;
    private final GameStateModel model;

    // -------------------------------------------------- header and messages
    @FXML private Label phaseBetLabel, phaseDecideLabel, phaseResultsLabel;
    @FXML private Label nameLabel, connLabel, messageLabel;
    @FXML private Button disconnectButton;

    // -------------------------------------------------- dealer
    @FXML private VBox dealerPanel;
    @FXML private Label deckLabel;
    @FXML private HBox dealerCardsBox;

    // -------------------------------------------------- player
    @FXML private HBox playerCardsBox;
    @FXML private Spinner<Integer> anteSpinner, pairPlusSpinner;
    @FXML private Label anteErrorLabel, pairPlusErrorLabel;
    @FXML private TextField playField;
    @FXML private Button dealButton, playButton, foldButton;
    @FXML private Label wagerLabel, winningsLabel;

    // ---- raw protocol traffic aka the dark strip from the wireframes
    @FXML private TextArea trafficArea;

    private int lastValidAnte = Protocol.MIN_WAGER;
    private int lastValidPairPlus = 0;
    private boolean ready;             // false while initialize() is still building the screen
    private int renderedCardCount = -1;       // how many player cards were last drawn, so cards are only redrawn on change

    // kept in a field: the model only holds a weak reference to it
    private final InvalidationListener modelListener = obs -> refresh();

    public GameController(ScreenNavigator navigator, GameStateModel model, NetworkService network) {
        this.navigator = navigator;
        this.model = model;
    }

    @FXML
    private void initialize() {
        anteSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                Protocol.MIN_WAGER, Protocol.MAX_WAGER, Protocol.MIN_WAGER, Protocol.WAGER_STEP));
        pairPlusSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(
                0, Protocol.MAX_WAGER, 0, Protocol.WAGER_STEP));
        watch(anteSpinner, true);
        watch(pairPlusSpinner, false);

        // the screen redraws whenever ANY model value it shows changes. weak listeners mean an old screen that has been replaced
        // does not stay alive just because the model still points at it
        InvalidationListener weak = new WeakInvalidationListener(modelListener);
        model.phaseProperty().addListener(weak);
        model.connectionStatusProperty().addListener(weak);
        model.serverMessageProperty().addListener(weak);
        model.errorMessageProperty().addListener(weak);
        model.playerNameProperty().addListener(weak);
        model.clientIdProperty().addListener(weak);
        model.winningsProperty().addListener(weak);
        model.anteBetProperty().addListener(weak);
        model.pairPlusBetProperty().addListener(weak);
        model.getPlayerCards().addListener(weak);
        model.getTraffic().addListener(weak);

        ready = true;
        refresh();
    }

    // re-validates on every change and lets Esc restore the last valid value
    private void watch(Spinner<Integer> spinner, boolean isAnte) {
        spinner.getEditor().textProperty().addListener((obs, oldText, newText) -> refresh());
        spinner.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                int restore = isAnte ? lastValidAnte : lastValidPairPlus;
                spinner.getEditor().setText(String.valueOf(restore));
                spinner.getValueFactory().setValue(restore);
                event.consume();
            }
        });
    }

    // -------------------------------------------------- button handlers
    @FXML
    private void onDeal() {
        if (model.getPhase() != ClientPhase.AWAITING_BET) {
            return;
        }
        String error = validateWagers();
        if (error != null) {
            messageLabel.setText(error);
            return;
        }
        // instead of service.placeWagers() + service.deal(), ask the server to do it
        navigator.request(Message.of(Protocol.BET, readWager(anteSpinner), readWager(pairPlusSpinner)));
    }

    @FXML
    private void onPlay() {
        if (model.getPhase() == ClientPhase.AWAITING_DECISION) {
            navigator.request(Message.of(Protocol.PLAY));
        }
    }

    @FXML
    private void onFold() {
        if (model.getPhase() == ClientPhase.AWAITING_DECISION) {
            navigator.request(Message.of(Protocol.FOLD));
        }
    }

    // during a round, Disconnect asks first ("Keep Playing" is the safe default) in the betting phase nothing
    // can be lost, so it just disconnects
    @FXML
    private void onDisconnect() {
        if (model.getPhase() == ClientPhase.AWAITING_DECISION) {
            ButtonType keep = new ButtonType("Keep Playing", ButtonBar.ButtonData.CANCEL_CLOSE);
            ButtonType end = new ButtonType("Disconnect", ButtonBar.ButtonData.OK_DONE);
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "The current round will be lost and you will leave the table.", keep, end);
            confirm.setTitle("Disconnect?");
            confirm.setHeaderText("Disconnect?");
            ((Button) confirm.getDialogPane().lookupButton(keep)).setDefaultButton(true);
            ((Button) confirm.getDialogPane().lookupButton(end)).setDefaultButton(false);

            Optional<ButtonType> choice = confirm.showAndWait();
            if (choice.isEmpty() || choice.get() == keep) {
                return;
            }
        }
        navigator.disconnect();
    }

    // -------------------------------------------------- keeping the screen in sync
    // single place that makes the screen match the model
    private void refresh() {
        if (!ready) {
            return;
        }
        ClientPhase phase = model.getPhase();
        boolean hasCards = !model.getPlayerCards().isEmpty();
        boolean betting = phase == ClientPhase.AWAITING_BET;
        boolean deciding = phase == ClientPhase.AWAITING_DECISION;
        boolean waiting = phase == ClientPhase.WAITING_FOR_SERVER;

        setChip(phaseBetLabel, betting || (waiting && !hasCards));
        setChip(phaseDecideLabel, deciding || (waiting && hasCards));
        setChip(phaseResultsLabel, phase == ClientPhase.ROUND_OVER);

        String wagerError = betting ? validateWagers() : clearWagerErrors();

        anteSpinner.setDisable(!betting);
        pairPlusSpinner.setDisable(!betting);
        Integer ante = parseWager(anteSpinner);
        playField.setText(betting ? (ante != null && isValidAnte(ante) ? Money.plain(ante) : "—")
                : Money.plain(model.anteBetProperty().get()));

        // every action is enabled only in the phase where the server will accept it
        dealButton.setDisable(!betting || wagerError != null);
        playButton.setDisable(!deciding);
        foldButton.setDisable(!deciding);
        playButton.setText(deciding ? "Play (+" + Money.plain(model.anteBetProperty().get()) + ")" : "Play");
        disconnectButton.setDisable(phase == ClientPhase.DISCONNECTED);

        nameLabel.setText(model.playerNameProperty().get() + "  [id " + model.clientIdProperty().get() + "]");
        String status = model.getConnectionStatus();
        connLabel.setText("● " + status);
        connLabel.getStyleClass().removeAll("status-ok", "status-bad", "status-idle");
        connLabel.getStyleClass().add("ESTABLISHED".equals(status) ? "status-ok" : "status-bad");

        wagerLabel.setText("Wagered: " + Money.plain(model.anteBetProperty().get() + model.pairPlusBetProperty().get()));
        winningsLabel.setText("Total winnings: " + Money.signed(model.getWinnings()));

        boolean hasError = !model.getErrorMessage().isEmpty();
        messageLabel.setText(messageFor(phase, wagerError));
        messageLabel.getStyleClass().removeAll("message-warning", "message-error");
        if (hasError) {
            messageLabel.getStyleClass().add("message-error");
        } else if (wagerError != null && betting) {
            messageLabel.getStyleClass().add("message-warning");
        }

        trafficArea.setText(String.join("\n", model.getTraffic()));
        renderCards();
    }

    private String messageFor(ClientPhase phase, String wagerError) {
        if (!model.getErrorMessage().isEmpty()) {
            return "ERROR: " + model.getErrorMessage();   // the server's reason, shown as it was sent
        }
        return switch (phase) {
            case AWAITING_BET -> wagerError != null ? wagerError
                    : "NEXT: Set your Ante (" + WAGER_RULE + "), add an optional Pair Plus, then press DEAL.";
            case AWAITING_DECISION -> "NEXT: Check your cards, then choose PLAY (+"
                    + Money.plain(model.anteBetProperty().get()) + ") or FOLD.";
            case WAITING_FOR_SERVER -> "Waiting for the dealer...";
            default -> model.serverMessageProperty().get();
        };
    }

    // draws the card boxes, but only when the number of dealt cards changed
    private void renderCards() {
        int count = model.getPlayerCards().size();
        if (count == renderedCardCount) {
            return;
        }
        boolean newlyDealt = count > 0 && renderedCardCount <= 0;
        renderedCardCount = count;
        if (count == 0) {
            CardViews.fillEmpty(playerCardsBox, 3);
            CardViews.fillEmpty(dealerCardsBox, 3);
            return;
        }
        CardViews.fill(playerCardsBox, model.getPlayerCards(), true);
        CardViews.fillFaceDown(dealerCardsBox, 3);            // the dealer's real cards arrive only in RESULT
        if (newlyDealt && !navigator.isReduceMotion()) {
            List<Node> dealt = new ArrayList<>(playerCardsBox.getChildren());
            dealt.addAll(dealerCardsBox.getChildren());
            Platform.runLater(() -> playDealAnimation(dealt));
        }
    }

    // A1: every card slides from the deck to its place, one after another
    private void playDealAnimation(List<Node> cards) {
        if (dealerPanel.getScene() == null) {
            return;
        }
        Parent root = dealerPanel.getScene().getRoot();
        root.applyCss();
        root.layout();

        Bounds deck = deckLabel.localToScene(deckLabel.getBoundsInLocal());
        double deckX = deck.getMinX() + deck.getWidth() / 2;
        double deckY = deck.getMinY() + deck.getHeight() / 2;

        ParallelTransition all = new ParallelTransition();
        int order = 0;
        for (Node card : cards) {
            Bounds b = card.localToScene(card.getBoundsInLocal());
            double dx = deckX - (b.getMinX() + b.getWidth() / 2);
            double dy = deckY - (b.getMinY() + b.getHeight() / 2);
            Animation slide = Animations.dealCard(card, dx, dy, order * 110);
            all.getChildren().add(slide);
            order++;
        }
        all.play();
    }

    // -------------------------------------------------- wager validation: specifically for typing mistakes only
    // the server is the one that really validates, these checks just give instant feedback
    private static boolean isValidAnte(int amount) {
        return amount >= Protocol.MIN_WAGER && amount <= Protocol.MAX_WAGER && amount % Protocol.WAGER_STEP == 0;
    }

    private static boolean isValidPairPlus(int amount) {
        return amount == 0 || isValidAnte(amount);
    }

    // the number typed or stepped into a spinner, or null if the text is not a whole number
    private Integer parseWager(Spinner<Integer> spinner) {
        try {
            return Integer.parseInt(spinner.getEditor().getText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int readWager(Spinner<Integer> spinner) {
        Integer value = parseWager(spinner);
        return value == null ? -1 : value;
    }

    // marks invalid spinners and returns the first problem as text. null when everything is valid
    private String validateWagers() {
        String firstError = null;

        Integer ante = parseWager(anteSpinner);
        boolean anteOk = ante != null && isValidAnte(ante);
        setError(anteSpinner, anteErrorLabel, !anteOk, "Ante must be " + WAGER_RULE);
        if (anteOk) {
            lastValidAnte = ante;
        } else {
            firstError = "⚠️ Ante must be " + WAGER_RULE + ". Fix it to continue.";
        }

        Integer pairPlus = parseWager(pairPlusSpinner);
        boolean pairPlusOk = pairPlus != null && isValidPairPlus(pairPlus);
        setError(pairPlusSpinner, pairPlusErrorLabel, !pairPlusOk, "Pair Plus must be $0 or " + WAGER_RULE);
        if (pairPlusOk) {
            lastValidPairPlus = pairPlus;
        } else if (firstError == null) {
            firstError = "⚠️ Pair Plus must be $0 (none) or " + WAGER_RULE + ". Fix it to continue.";
        }
        return firstError;
    }

    private String clearWagerErrors() {
        setError(anteSpinner, anteErrorLabel, false, "");
        setError(pairPlusSpinner, pairPlusErrorLabel, false, "");
        return null;
    }

    private void setError(Spinner<Integer> spinner, Label errorLabel, boolean error, String text) {
        spinner.getStyleClass().remove("error-field");
        if (error) {
            spinner.getStyleClass().add("error-field");
        }
        errorLabel.setText(text);
        errorLabel.setVisible(error);
        errorLabel.setManaged(error);
    }

    // active chip = filled & marked with a triangle, so the phase isn't shown by color alone
    private void setChip(Label chip, boolean active) {
        chip.getStyleClass().remove("phase-chip-active");
        String plain = chip.getText().replace("▶ ", "");
        if (active) {
            chip.getStyleClass().add("phase-chip-active");
            chip.setText("▶ " + plain);
        } else {
            chip.setText(plain);
        }
    }
}
