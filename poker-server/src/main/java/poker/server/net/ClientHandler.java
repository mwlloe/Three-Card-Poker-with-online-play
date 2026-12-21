package poker.server.net;

import poker.protocol.Message;
import poker.protocol.Protocol;
import poker.protocol.ProtocolException;
import poker.server.ServerEventListener;
import poker.server.game.GameCoordinator;
import poker.server.game.PlayerSession;
import poker.server.registry.ClientInfo;
import poker.server.registry.ClientRegistry;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
the worker thread body for one client: it blocks on readLine(), handles each line, writes the replies
one handler = one socket = one PlayerSession, and all three are only ever used by this handlers thread

it should never let one bad client hurt the server, so:
   - a malformed line gets ERROR > MALFORMED and the loop goes on
   - an unexpected exception while handling a request gets ERROR > INTERNAL and the loop goes on
   - a broken connection ends this handler only; the finally block always cleans up :)
 */
public class ClientHandler implements Runnable {
    private static final int JOIN_TIMEOUT_MS = 30_000;     // a client that never sends "JOIN" is dropped

    private final Socket socket;
    private final ClientRegistry registry;
    private final GameCoordinator coordinator;
    private final ServerEventListener listener;
    private final PokerServer owner;
    private final String remote;

    private BufferedWriter out;
    private ClientInfo info;            // null until 'JOIN' succeeds
    private PlayerSession session;
    private volatile boolean closing;      // set when user closes the socket on purpose
    private boolean quitRequested;

    public ClientHandler(Socket socket, ClientRegistry registry, GameCoordinator coordinator,
                         ServerEventListener listener, PokerServer owner) {
        this.socket = socket;
        this.registry = registry;
        this.coordinator = coordinator;
        this.listener = listener;
        this.owner = owner;
        this.remote = String.valueOf(socket.getRemoteSocketAddress()).replaceFirst("^/", "");
    }

    @Override
    public void run() {
        try {
            socket.setSoTimeout(JOIN_TIMEOUT_MS);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            listener.onGameEvent("connection opened from " + remote);

            String line;
            while ((line = in.readLine()) != null) {
                if (handleLine(line)) {
                    break;                     // QUIT or a failed join
                }
            }
            if (!quitRequested && !closing) {
                listener.onError(label() + " disconnected without QUIT (end of stream)");
            }
        } catch (SocketTimeoutException e) {
            listener.onError(remote + " did not send JOIN within " + (JOIN_TIMEOUT_MS / 1000) + " s, dropping it");
        } catch (IOException e) {
            if (!closing) {
                listener.onError(label() + " connection error: " + e.getMessage());
            }
        } finally {
            cleanup();
        }
    }

    // returns true when this handler should stop
    private boolean handleLine(String line) throws IOException {
        Message message;
        try {
            message = Message.parse(line);
        } catch (ProtocolException e) {
            listener.onError(label() + " malformed message: " + e.getMessage());
            send(Message.error(Protocol.ERR_MALFORMED, e.getMessage()));
            return false;
        }

        if (Protocol.QUIT.equals(message.type())) {
            quitRequested = true;
            send(Message.of(Protocol.GOODBYE));
            return true;
        }
        if (Protocol.JOIN.equals(message.type())) {
            return handleJoin(message);
        }
        if (session == null) {
            listener.onError(remote + " sent " + message.type() + " before JOIN");
            send(Message.error(Protocol.ERR_NOT_JOINED, "send JOIN|name first"));
            return false;
        }
        try {
            for (Message reply : coordinator.handle(session, message)) {
                send(reply);
            }
        } catch (RuntimeException e) {
            // a bug in game code must not kill the connection or the server
            listener.onError(label() + " internal error while handling " + message.type() + ": " + e);
            send(Message.error(Protocol.ERR_INTERNAL, "the server could not handle that request"));
            send(coordinator.stateMessage(session));
        }
        return false;
    }

    // JOIN > name  ->  WELCOME > id and state, or error and the connection is closed
    private boolean handleJoin(Message message) throws IOException {
        if (info != null) {
            send(Message.error(Protocol.ERR_ALREADY_JOINED, "you already joined as " + info.getName()));
            return false;
        }
        if (message.argCount() != 1) {
            listener.onError(remote + " malformed JOIN");
            send(Message.error(Protocol.ERR_MALFORMED, "JOIN needs one argument: JOIN|name"));
            return true;
        }
        String name = message.arg(0);
        if (!name.matches(Protocol.NAME_REGEX)) {
            listener.onError(remote + " rejected: bad player name");
            send(Message.error(Protocol.ERR_BAD_NAME, "name must be 1-16 letters, digits or _"));
            return true;
        }
        Optional<ClientInfo> registered = registry.register(name, remote);     // atomic name check + id assignment
        if (registered.isEmpty()) {
            listener.onError(remote + " rejected: name " + name + " is already taken");
            send(Message.error(Protocol.ERR_NAME_TAKEN, "the name " + name + " is already in use"));
            return true;
        }
        info = registered.get();
        session = new PlayerSession(info);
        socket.setSoTimeout(0);               // joined: wait for requests as long as needed
        send(Message.of(Protocol.WELCOME, info.getId()));
        send(coordinator.stateMessage(session));
        listener.onClientJoined(info);
        listener.onGameEvent(label() + " joined from " + remote);
        return false;
    }

    // one writer per socket, but synchronized anyway
    private synchronized void send(Message message) throws IOException {
        out.write(message.toWire());
        out.write('\n');
        out.flush();
    }

    // called by PokerServer.stop(), from another thread, to make the blocking readLine() end
    void close() {
        closing = true;
        closeQuietly();
    }

    private void cleanup() {
        if (info != null) {
            registry.remove(info.getId());
            info.setStatus("DISCONNECTED");
            listener.onClientLeft(info);
            listener.onGameEvent(label() + " left (" + (quitRequested ? "QUIT" : "connection closed") + ")");
        } else {
            listener.onGameEvent("connection from " + remote + " closed before JOIN");
        }
        closeQuietly();
        owner.handlerFinished(this);
    }

    private void closeQuietly() {
        try {
            socket.close();
        } catch (IOException ignored) {}
    }

    private String label() {
        return info == null ? remote : "client " + info.getId() + " (" + info.getName() + ")";
    }
}
