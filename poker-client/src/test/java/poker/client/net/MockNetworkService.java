package poker.client.net;

import poker.protocol.Message;
import poker.protocol.ProtocolException;

import java.util.ArrayList;
import java.util.List;

/**
fake network for the TestFX tests: no sockets, no threads, no timing. the test decides exactly which
server messages arrive and when, so the interface can be tested without depending on a live server
 */
public class MockNetworkService implements NetworkService {
    private NetworkListener listener;
    private final List<Message> sent = new ArrayList<>();
    private String failNextConnectWith;      // when set, the next connect() fails with this text
    private boolean connected;
    private String connectedName;

    // ------------------------------------------------------------------ NetworkService
    @Override
    public void connect(String host, int port, String name) {
        if (failNextConnectWith != null) {
            String reason = failNextConnectWith;
            failNextConnectWith = null;
            listener.onConnectFailed(reason);
            return;
        }
        connected = true;
        connectedName = name;
        sent.add(Message.of("JOIN", name));
        // what the real server answers to a successful join
        listener.onMessage(Message.of("WELCOME", 101));
        listener.onMessage(Message.of("STATE", "AWAITING_BET", 0, 0, 0));
    }

    @Override
    public void send(Message message) {
        sent.add(message);
    }

    @Override
    public void disconnect() {
        connected = false;
        sent.add(Message.of("QUIT"));
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    @Override
    public void setListener(NetworkListener listener) {
        this.listener = listener;
    }

    // ------------------------------------------------------------------ helpers for the tests
    public void failNextConnect(String reason) {
        failNextConnectWith = reason;
    }

    // pretends the server sent this line
    public void simulateServer(String wireLine) {
        try {
            listener.onMessage(Message.parse(wireLine));
        } catch (ProtocolException e) {
            throw new IllegalArgumentException(e);
        }
    }

    // pretends the connection broke
    public void simulateDrop(String reason) {
        connected = false;
        listener.onDisconnected(reason);
    }

    // every message the client sent, as wire text
    public List<String> sentLines() {
        List<String> lines = new ArrayList<>();
        for (Message m : sent) {
            lines.add(m.toWire());
        }
        return lines;
    }

    public String getConnectedName() {
        return connectedName;
    }
}
