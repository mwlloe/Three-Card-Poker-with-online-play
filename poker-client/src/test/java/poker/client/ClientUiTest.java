package poker.client;

import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;
import poker.client.model.GameStateModel;
import poker.client.net.MockNetworkService;
import poker.client.net.ServerMessageDispatcher;
import poker.ui.ScreenNavigator;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
TestFX tests for the client interface only
they never touch a real socket: the app is wired to a MockNetworkService, and the tests feed it the exact server
messages they want, so nothing depends on timing or on a server being up
reduce motion is switched on, so no fade or card animation can make a check flaky
 */
@ExtendWith(ApplicationExtension.class)
class ClientUiTest {
    private GameStateModel model;
    private MockNetworkService network;

    // same wiring as PokerClientApp.start(), but with the mock network
    @Start
    private void start(Stage stage) {
        model = new GameStateModel();
        network = new MockNetworkService();
        network.setListener(new ServerMessageDispatcher(model));
        ScreenNavigator navigator = new ScreenNavigator(stage, model, network);
        navigator.setReduceMotion(true);
        navigator.show(ScreenNavigator.Screen.CONNECT);
        stage.show();
    }

    // ------------------------------------------------------------------ small helpers
    private static void settle() {
        WaitForAsyncUtils.waitForFxEvents();
    }

    // waits up to 5 s for something that happens on the javafx thread, instead of guessing how long it takes
    private static void waitUntil(String what, BooleanSupplier condition) {
        try {
            WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, condition::getAsBoolean);
        } catch (TimeoutException e) {
            fail("timed out waiting for " + what);
        }
    }

    private boolean present(FxRobot robot, String selector) {
        return robot.lookup(selector).tryQuery().isPresent();
    }

    // types a name and presses connect, without expecting a particular result
    private void typeNameAndConnect(FxRobot robot, String name) {
        robot.clickOn("#nameField").write(name);
        robot.clickOn("#connectButton");
        settle();
    }

    // connects with the mock and waits until the game screen is really showing
    private void joinAs(FxRobot robot, String name) {
        typeNameAndConnect(robot, name);
        waitUntil("the game screen", () -> present(robot, "#dealButton"));
    }

    private void toDecisionPhase(FxRobot robot) {
        network.simulateServer("CARDS|QS,QD,7C");
        network.simulateServer("STATE|AWAITING_DECISION|15|10|5");
        settle();
        waitUntil("play to be enabled", () -> !robot.lookup("#playButton").queryButton().isDisabled());
    }

    // ================================================================== connection screen: controls and input
    @Test
    void connectButtonStaysDisabledUntilAValidNameIsTyped(FxRobot robot) {
        Button connect = robot.lookup("#connectButton").queryButton();
        assertTrue(connect.isDisabled());               // host and port have defaults, the name is empty

        robot.clickOn("#nameField").write("alex");
        settle();
        assertFalse(connect.isDisabled());
        assertEquals("localhost", robot.lookup("#hostField").queryAs(TextField.class).getText());
        assertEquals("5000", robot.lookup("#portField").queryAs(TextField.class).getText());
    }

    @Test
    void invalidPortOrNameDisablesConnectAndShowsAMessage(FxRobot robot) {
        robot.clickOn("#nameField").write("alex");
        TextField port = robot.lookup("#portField").queryAs(TextField.class);
        robot.interact(() -> port.setText("99999"));       // above the highest port
        settle();
        assertTrue(robot.lookup("#connectButton").queryButton().isDisabled());
        Label portError = robot.lookup("#portError").queryAs(Label.class);
        assertTrue(portError.isVisible());
        assertTrue(portError.getText().contains("Port"));

        robot.interact(() -> port.setText("5000"));
        robot.clickOn("#nameField").write("!!");         // characters that are not allowed in a name
        settle();
        assertTrue(robot.lookup("#connectButton").queryButton().isDisabled());
        assertTrue(robot.lookup("#nameError").queryAs(Label.class).isVisible());
    }

    // ================================================================== navigation between screens
    @Test
    void connectingMovesToTheGameScreen(FxRobot robot) {
        assertFalse(present(robot, "#dealButton"));
        joinAs(robot, "alex");

        assertTrue(present(robot, "#dealButton"));       // game screen is showing
        assertFalse(present(robot, "#connectButton"));
        assertEquals("alex", network.getConnectedName());
        assertTrue(network.sentLines().contains("JOIN|alex"));
    }

    @Test
    void resultMovesToResultsScreenAndNewRoundGoesBackToTheGame(FxRobot robot) {
        joinAs(robot, "alex");
        toDecisionPhase(robot);
        network.simulateServer("RESULT|WIN|KH,9C,4D|High Card|true|Pair|10|10|5|10|10|5|25|40");
        settle();
        waitUntil("the results screen", () -> present(robot, "#nextRoundButton"));

        assertTrue(present(robot, "#nextRoundButton"));       // Results screen is showing
        assertFalse(present(robot, "#dealButton"));
        assertEquals("+$25", robot.lookup("#playerRoundTotalLabel").queryAs(Label.class).getText());
        assertEquals("+$40", robot.lookup("#playerTotalWinningsLabel").queryAs(Label.class).getText());

        robot.clickOn("#nextRoundButton");
        settle();
        assertTrue(network.sentLines().contains("NEW_ROUND"));
        assertTrue(robot.lookup("#nextRoundButton").queryButton().isDisabled());   // locked until the server answers
        network.simulateServer("STATE|AWAITING_BET|40|0|0");       // the server's answer
        settle();
        waitUntil("the game screen", () -> present(robot, "#dealButton"));
        assertTrue(present(robot, "#dealButton"));      // back on the game screen
    }

    // ================================================================== betting controls, enabled / disabled
    @Test
    void bettingPhaseEnablesDealAndDisablesPlayAndFold(FxRobot robot) {
        joinAs(robot, "alex");
        assertFalse(robot.lookup("#dealButton").queryButton().isDisabled());
        assertTrue(robot.lookup("#playButton").queryButton().isDisabled());
        assertTrue(robot.lookup("#foldButton").queryButton().isDisabled());
        assertFalse(robot.lookup("#anteSpinner").queryAs(Spinner.class).isDisabled());

        robot.clickOn("#dealButton");
        settle();
        assertTrue(network.sentLines().contains("BET|5|0"));       // the default wagers, sent as one bet request
        assertTrue(robot.lookup("#dealButton").queryButton().isDisabled());   // locked while waiting for the server
    }

    @Test
    void anInvalidAnteDisablesDealAndShowsAnError(FxRobot robot) {
        joinAs(robot, "alex");
        Spinner<?> ante = robot.lookup("#anteSpinner").queryAs(Spinner.class);
        robot.interact(() -> ante.getEditor().setText("30"));    // above the $25 maximum
        settle();

        assertTrue(robot.lookup("#dealButton").queryButton().isDisabled());
        Label error = robot.lookup("#anteErrorLabel").queryAs(Label.class);
        assertTrue(error.isVisible());
        assertTrue(error.getText().contains("$5"));

        robot.interact(() -> ante.getEditor().setText("10"));   // fixing it enables "deal" again
        settle();
        assertFalse(robot.lookup("#dealButton").queryButton().isDisabled());
        assertFalse(error.isVisible());
    }

    @Test
    void decisionPhaseEnablesPlayAndFoldAndLocksTheBets(FxRobot robot) {
        joinAs(robot, "alex");
        toDecisionPhase(robot);

        assertFalse(robot.lookup("#playButton").queryButton().isDisabled());
        assertFalse(robot.lookup("#foldButton").queryButton().isDisabled());
        assertTrue(robot.lookup("#dealButton").queryButton().isDisabled());
        assertTrue(robot.lookup("#anteSpinner").queryAs(Spinner.class).isDisabled());

        robot.clickOn("#playButton");
        settle();
        assertTrue(network.sentLines().contains("PLAY"));
        assertTrue(robot.lookup("#playButton").queryButton().isDisabled());   // waiting for "result"
    }

    // ================================================================== server messages and connection errors
    @Test
    void aServerErrorIsShownInTheBanner(FxRobot robot) {
        joinAs(robot, "alex");
        network.simulateServer("ERROR|BAD_PHASE|BET is not allowed in phase AWAITING_DECISION");
        settle();
        waitUntil("the error text", () -> present(robot, "#messageLabel")
                && robot.lookup("#messageLabel").queryAs(Label.class).getText().contains("BAD_PHASE"));

        String text = robot.lookup("#messageLabel").queryAs(Label.class).getText();
        assertTrue(text.contains("BAD_PHASE"));
        assertTrue(text.contains("not allowed"));
    }

    @Test
    void aFailedConnectShowsTheReasonAndStaysOnTheConnectScreen(FxRobot robot) {
        network.failNextConnect("ECONNREFUSED: nothing is listening on localhost:5000. Is dealerd running?");
        typeNameAndConnect(robot, "alex");
        waitUntil("the error box", () -> robot.lookup("#errorLabel").queryAs(Label.class).isVisible());

        Label error = robot.lookup("#errorLabel").queryAs(Label.class);
        assertTrue(error.isVisible());
        assertTrue(error.getText().contains("ECONNREFUSED"));
        assertTrue(robot.lookup("#statusLabel").queryAs(Label.class).getText().contains("CLOSED"));
        assertEquals("RETRY", robot.lookup("#connectButton").queryButton().getText());
        assertEquals("alex", robot.lookup("#nameField").queryAs(TextField.class).getText());   // input is kept
        assertFalse(present(robot, "#dealButton"));
    }

    @Test
    void aRejectedJoinShowsTheServersReason(FxRobot robot) {
        // the server refuses the name: ERROR arrives while the client is still connecting
        robot.clickOn("#nameField").write("alex");
        robot.interact(() -> model.beginConnecting("localhost", 5000, "alex"));   // as if "CONNECT" had just been pressed
        network.simulateServer("ERROR|NAME_TAKEN|the name alex is already in use");
        settle();
        waitUntil("the error box", () -> robot.lookup("#errorLabel").queryAs(Label.class).isVisible());

        assertTrue(robot.lookup("#errorLabel").queryAs(Label.class).getText().contains("NAME_TAKEN"));
        assertTrue(present(robot, "#connectButton"));
    }

    @Test
    void aLostConnectionOpensTheDialogAndBackToConnectReturns(FxRobot robot) {
        joinAs(robot, "alex");
        toDecisionPhase(robot);
        network.simulateDrop("EOF: the server closed the connection");
        settle();
        waitUntil("the connection lost dialog", () -> present(robot, "#lostDialog"));

        assertTrue(present(robot, "#lostDialog"));
        assertTrue(present(robot, "Reconnect"));
        robot.clickOn("Back to Connect");
        settle();
        assertTrue(present(robot, "#connectButton"));
        assertEquals("alex", robot.lookup("#nameField").queryAs(TextField.class).getText());
    }
}
