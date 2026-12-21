package poker.controller;

import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.util.Duration;
import poker.client.model.ClientPhase;
import poker.client.model.GameStateModel;
import poker.client.model.RoundResultView;
import poker.client.net.NetworkService;
import poker.protocol.Message;
import poker.protocol.Protocol;
import poker.ui.Animations;
import poker.ui.CardViews;
import poker.ui.Money;
import poker.ui.ScreenNavigator;

/**
controller for results.fxml ~ screen 3 ~
it only displays the RoundResultView that the server sent - no calculations done here

something that changed from the last project; the server sends the finished numbers and the hand names as text, so this class has no game logic
at all. it also lost the second player panel, so every client is one player
 */
public class ResultsController {
    private final ScreenNavigator navigator;
    private final GameStateModel model;

    @FXML private Label summaryLabel, statusLabel;
    @FXML private Button nextRoundButton, disconnectButton;

    @FXML private HBox dealerCardsBox;
    @FXML private Label dealerHandLabel, dealerQualifiesLabel;

    @FXML private HBox playerCardsBox;
    @FXML private Label playerTitleLabel, playerHandLabel;
    @FXML private Label playerAnteLabel, playerPlayLabel, playerPairPlusLabel;
    @FXML private Label playerRoundTotalLabel, playerTotalWinningsLabel;

    private final InvalidationListener modelListener = obs -> refreshControls();

    public ResultsController(ScreenNavigator navigator, GameStateModel model, NetworkService network) {
        this.navigator = navigator;
        this.model = model;
    }

    @FXML
    private void initialize() {
        nextRoundButton.setDefaultButton(true); // Enter = "Play Another Round"

        InvalidationListener weak = new WeakInvalidationListener(modelListener);
        model.phaseProperty().addListener(weak);
        model.errorMessageProperty().addListener(weak);
        refreshControls();

        RoundResultView result = model.getLastResult();
        if (result == null) {
            summaryLabel.setText("No round has been played yet.");
            return;
        }

        CardViews.fill(dealerCardsBox, model.getDealerCards(), true);
        dealerHandLabel.setText("Dealer's hand: " + result.dealerRank());
        dealerQualifiesLabel.setText(result.dealerQualifies()
                ? "Dealer QUALIFIES (Queen-high or better)"
                : "Dealer does NOT qualify (needs Queen-high or better)");

        playerTitleLabel.setText(model.playerNameProperty().get().toUpperCase() + " - " + headline(result.outcome()));
        CardViews.fill(playerCardsBox, model.getPlayerCards(), true);
        if (result.folded()) {
            CardViews.dim(playerCardsBox);
        }
        playerHandLabel.setText(result.playerRank() + (result.folded() ? " (folded, not compared)" : ""));

        show(playerAnteLabel, result.anteBet(), result.anteResult(), result.folded() ? " (forfeited)" : "");
        if (result.folded()) {
            playerPlayLabel.setText("not placed");
        } else {
            show(playerPlayLabel, result.playBet(), result.playResult(), "");
        }
        if (result.pairPlusBet() == 0) {
            playerPairPlusLabel.setText("none");
        } else {
            show(playerPairPlusLabel, result.pairPlusBet(), result.pairPlusResult(), result.folded() ? " (forfeited)" : "");
        }
        style(playerRoundTotalLabel, result.roundTotal());
        style(playerTotalWinningsLabel, result.totalWinnings());
        playerRoundTotalLabel.setText(Money.signed(result.roundTotal()));
        playerTotalWinningsLabel.setText(Money.signed(result.totalWinnings()));

        summaryLabel.setText("Round complete: " + sentence(result) + ".");

        // A3: the winning hand 'pulses' and the payout numbers count up
        if (!navigator.isReduceMotion()) {
            ParallelTransition emphasis = new ParallelTransition();
            if ("WIN".equals(result.outcome()) || result.pairPlusResult() > 0) {
                emphasis.getChildren().add(Animations.pulse(playerCardsBox));
            }
            emphasis.getChildren().add(Animations.countTo(playerRoundTotalLabel, 0, result.roundTotal(), Money::signed, 800));
            emphasis.getChildren().add(Animations.countTo(playerTotalWinningsLabel,
                    result.totalWinnings() - result.roundTotal(), result.totalWinnings(), Money::signed, 800));
            PauseTransition wait = new PauseTransition(Duration.millis(350));   // let the screen finish fading in
            wait.setOnFinished(e -> emphasis.play());
            wait.play();
        }
    }

    // the button is only available while the round is over. after a click it stays disabled until the server answers
    private void refreshControls() {
        nextRoundButton.setDisable(model.getPhase() != ClientPhase.ROUND_OVER);
        boolean hasError = !model.getErrorMessage().isEmpty();
        statusLabel.setText(hasError ? "ERROR: " + model.getErrorMessage() : "");
        statusLabel.setVisible(hasError);
        statusLabel.setManaged(hasError);
    }

    @FXML
    private void onPlayAnotherRound() {
        // another subtle change; instead of service.startNextRound(), ask the server. the game screen opens when its state arrives
        navigator.request(Message.of(Protocol.NEW_ROUND));
    }

    @FXML
    private void onDisconnect() {
        navigator.disconnect();  // changed the old "main menu" button
    }

    // ------------------------------------------------------------------ text helpers
    // these two switch on the outcome text sent by the server instead of the Outcome enum
    private static String headline(String outcome) {
        return switch (outcome) {
            case "WIN" -> "WINS ✅";
            case "LOSS" -> "LOSES ❎";
            case "PUSH" -> "PUSH (tie) =";
            case "FOLDED" -> "FOLDED ❎";
            case "DEALER_DID_NOT_QUALIFY" -> "DEALER DID NOT QUALIFY =";
            default -> outcome;
        };
    }

    private String sentence(RoundResultView result) {
        String name = model.playerNameProperty().get();
        return switch (result.outcome()) {
            case "WIN" -> name + " beat the dealer";
            case "LOSS" -> name + " lost to the dealer";
            case "PUSH" -> name + " tied the dealer";
            case "FOLDED" -> name + " folded";
            case "DEALER_DID_NOT_QUALIFY" -> "Dealer did not qualify for " + name;
            default -> result.outcome();
        };
    }

    // "$10  ->  +$10", or "$10  ->  returned" for a push
    private static void show(Label label, int bet, int result, String suffix) {
        if (bet == 0) {
            label.setText("-");
            return;
        }
        label.setText(Money.plain(bet) + "  →  " + (result == 0 ? "returned" : Money.signed(result)) + suffix);
        style(label, result);
    }

    // color is only a bonus: the text already carries +/- and words
    private static void style(Label label, int amount) {
        label.getStyleClass().removeAll("win-text", "loss-text");
        if (amount > 0) {
            label.getStyleClass().add("win-text");
        } else if (amount < 0) {
            label.getStyleClass().add("loss-text");
        }
    }
}
