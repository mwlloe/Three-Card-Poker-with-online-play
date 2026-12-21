package poker.client.model;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import poker.protocol.Message;
import poker.protocol.Protocol;
import poker.protocol.ProtocolException;

import java.util.ArrayList;
import java.util.List;

/**
everything the client screens show, as observable JavaFX properties. the controllers watch these
THREAD RULE: this class is only ever changed on the JavaFX Application Thread. network threads never call
it directly; ServerMessageDispatcher wraps every call in Platform.runLater(). that is why it needs no locks
it only stores what the server said, thus it never ranks a hand and never works out a payout
 */
public class GameStateModel {
    private static final int MAX_TRAFFIC_LINES = 4;

    private final ObjectProperty<ClientPhase> phase = new SimpleObjectProperty<>(ClientPhase.DISCONNECTED);
    private final StringProperty connectionStatus = new SimpleStringProperty("IDLE");   // IDLE, SYN_SENT, ESTABLISHED, CLOSED
    private final StringProperty serverMessage = new SimpleStringProperty("");
    private final StringProperty errorMessage = new SimpleStringProperty("");
    private final StringProperty playerName = new SimpleStringProperty("");
    private final IntegerProperty clientId = new SimpleIntegerProperty();
    private final IntegerProperty winnings = new SimpleIntegerProperty();
    private final IntegerProperty anteBet = new SimpleIntegerProperty();
    private final IntegerProperty pairPlusBet = new SimpleIntegerProperty();
    private final ObservableList<CardView> playerCards = FXCollections.observableArrayList();
    private final ObservableList<CardView> dealerCards = FXCollections.observableArrayList();
    private final ObjectProperty<RoundResultView> lastResult = new SimpleObjectProperty<>();
    private final ObservableList<String> traffic = FXCollections.observableArrayList();

    private boolean connectionLost;       // true when the connection dropped by itself
    private String lastHost = "localhost";
    private int lastPort = Protocol.DEFAULT_PORT;
    private String lastName = "";

    // ================================================================== things the UI does
    // the user pressed CONNECT or RECONNECT
    public void beginConnecting(String host, int port, String name) {
        lastHost = host;
        lastPort = port;
        lastName = name;
        playerName.set(name);
        errorMessage.set("");
        serverMessage.set("");
        connectionLost = false;
        clearRound();
        winnings.set(0);
        connectionStatus.set("SYN_SENT");
        phase.set(ClientPhase.CONNECTING);
    }

    // a request was just sent: lock the controls until the server answers
    public void waitForServer() {
        errorMessage.set("");
        phase.set(ClientPhase.WAITING_FOR_SERVER);
    }

    // the user chose to disconnect or cancelled a connect attempt
    public void userDisconnected() {
        connectionLost = false;
        clearRound();
        winnings.set(0);
        errorMessage.set("");
        connectionStatus.set("IDLE");
        phase.set(ClientPhase.DISCONNECTED);
    }

    // the "connection lost" dialog was answered, so the flag is cleared
    public void acknowledgeLoss() {
        connectionLost = false;
    }

    public void logTraffic(String line) {
        traffic.add(line);
        while (traffic.size() > MAX_TRAFFIC_LINES) {
            traffic.remove(0);
        }
    }

    // ================================================================== things the network reports
    // the socket could not be opened
    public void connectFailed(String reason) {
        connectionLost = false;
        errorMessage.set(reason);
        connectionStatus.set("CLOSED");
        phase.set(ClientPhase.DISCONNECTED);
    }

    // the connection ended by itself. while still CONNECTING that is a failed connect, otherwise a real loss
    public void connectionLost(String reason) {
        ClientPhase current = phase.get();
        if (current == ClientPhase.DISCONNECTED) {
            return;              // already handled; i.e. the server rejected our JOIN
        }
        if (current == ClientPhase.CONNECTING) {
            connectFailed(reason);
            return;
        }
        errorMessage.set(reason);
        connectionStatus.set("CLOSED");
        connectionLost = true;        // set before the phase changes, the navigator reads it
        phase.set(ClientPhase.DISCONNECTED);
    }

    // applies one message from the server. unknown or damaged messages are ignored, not fatal
    public void apply(Message m) {
        try {
            switch (m.type()) {
                case Protocol.WELCOME -> onWelcome(m);
                case Protocol.STATE -> onState(m);
                case Protocol.CARDS -> onCards(m);
                case Protocol.RESULT -> onResult(m);
                case Protocol.ERROR -> onError(m);
                case Protocol.GOODBYE -> onGoodbye();
                default -> serverMessage.set("ignored unknown message " + m.type());
            }
        } catch (ProtocolException | RuntimeException e) {
            errorMessage.set("could not read a message from the server: " + e.getMessage());
        }
    }

    private void onWelcome(Message m) throws ProtocolException {
        clientId.set(m.intArg(0));
        connectionStatus.set("ESTABLISHED");
        serverMessage.set("connected as client " + m.arg(0));
    }

    // STATE: -> phase -> totalWinnings -> ante -> pairPlus
    private void onState(Message m) throws ProtocolException {
        ClientPhase next = ClientPhase.fromWire(m.arg(0));
        if (next == null) {
            throw new ProtocolException("unknown phase " + m.arg(0));
        }
        winnings.set(m.intArg(1));
        anteBet.set(m.intArg(2));
        pairPlusBet.set(m.intArg(3));
        if (next == ClientPhase.AWAITING_BET) {
            clearRound();         // a new round starts with empty hands
        }
        serverMessage.set(switch (next) {
            case AWAITING_BET -> "place your bets";
            case AWAITING_DECISION -> "bets accepted, cards dealt";
            default -> "round over";
        });
        phase.set(next);
    }

    private void onCards(Message m) throws ProtocolException {
        playerCards.setAll(parseCards(m.arg(0)));
    }

    private void onResult(Message m) throws ProtocolException {
        RoundResultView result = RoundResultView.fromMessage(m);
        dealerCards.setAll(parseCards(m.arg(1)));
        winnings.set(result.totalWinnings());
        lastResult.set(result);
        serverMessage.set("round complete");
        phase.set(ClientPhase.ROUND_OVER);
    }

    // ERROR: -> code -> text an error during CONNECTING means the server refused our JOIN 
    private void onError(Message m) {
        String code = m.argCount() > 0 ? m.arg(0) : "ERROR";
        String text = m.argCount() > 1 ? m.arg(1) : "";
        errorMessage.set(code + ": " + text);
        if (phase.get() == ClientPhase.CONNECTING) {
            connectionStatus.set("CLOSED");
            phase.set(ClientPhase.DISCONNECTED);
        }
    }

    private void onGoodbye() {
        connectionStatus.set("CLOSED");
        connectionLost = false;
        phase.set(ClientPhase.DISCONNECTED);
    }

    private static List<CardView> parseCards(String csv) throws ProtocolException {
        List<CardView> cards = new ArrayList<>();
        for (String part : csv.split(Protocol.CARD_SEPARATOR)) {
            cards.add(CardView.fromWire(part));
        }
        return cards;
    }

    private void clearRound() {
        playerCards.clear();
        dealerCards.clear();
        lastResult.set(null);
        anteBet.set(0);
        pairPlusBet.set(0);
    }

    // ================================================================== property accessors
    public ObjectProperty<ClientPhase> phaseProperty() { return phase; }
    public ClientPhase getPhase() { return phase.get(); }

    public StringProperty connectionStatusProperty() { return connectionStatus; }
    public String getConnectionStatus() { return connectionStatus.get(); }

    public StringProperty serverMessageProperty() { return serverMessage; }
    public StringProperty errorMessageProperty() { return errorMessage; }
    public String getErrorMessage() { return errorMessage.get(); }

    public StringProperty playerNameProperty() { return playerName; }
    public IntegerProperty clientIdProperty() { return clientId; }
    public IntegerProperty winningsProperty() { return winnings; }
    public int getWinnings() { return winnings.get(); }
    public IntegerProperty anteBetProperty() { return anteBet; }
    public IntegerProperty pairPlusBetProperty() { return pairPlusBet; }

    public ObservableList<CardView> getPlayerCards() { return playerCards; }
    public ObservableList<CardView> getDealerCards() { return dealerCards; }
    public ObjectProperty<RoundResultView> lastResultProperty() { return lastResult; }
    public RoundResultView getLastResult() { return lastResult.get(); }
    public ObservableList<String> getTraffic() { return traffic; }

    public boolean isConnectionLost() { return connectionLost; }
    public String getLastHost() { return lastHost; }
    public int getLastPort() { return lastPort; }
    public String getLastName() { return lastName; }
}
