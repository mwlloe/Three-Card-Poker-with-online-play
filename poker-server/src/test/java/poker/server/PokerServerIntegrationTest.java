package poker.server;

import org.junit.jupiter.api.Test;
import poker.server.game.GameCoordinator;
import poker.server.net.PokerServer;
import poker.server.registry.ClientInfo;
import poker.server.registry.ClientRegistry;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// these tests use real sockets on the loopback interface (port 0 = the OS picks a free port)
class PokerServerIntegrationTest {

    // a very small client, enough to talk to the server in a test
    private static final class TestClient implements AutoCloseable {
        final Socket socket;
        final BufferedReader in;
        final BufferedWriter out;

        TestClient(int port) throws IOException {
            socket = new Socket("127.0.0.1", port);
            socket.setSoTimeout(3000);      // a test should Never hang forever
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        void send(String line) throws IOException {
            out.write(line + "\n");
            out.flush();
        }

        String read() throws IOException {
            return in.readLine();
        }

        @Override public void close() throws IOException {
            socket.close();
        }
    }

    private static final class Recorder implements ServerEventListener {
        final List<String> errors = new CopyOnWriteArrayList<>();
        final List<String> joined = new CopyOnWriteArrayList<>();
        final List<String> left = new CopyOnWriteArrayList<>();

        @Override public void onClientJoined(ClientInfo c) { joined.add(c.getName()); }
        @Override public void onClientLeft(ClientInfo c) { left.add(c.getName()); }
        @Override public void onError(String text) { errors.add(text); }
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        long end = System.currentTimeMillis() + 3000;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
        assertTrue(condition.getAsBoolean(), "condition was not met in time");
    }

    private static PokerServer startServer(ClientRegistry registry, Recorder recorder) throws IOException {
        PokerServer server = new PokerServer(registry, new GameCoordinator(recorder), recorder);
        server.start(0);
        return server;
    }

    @Test
    void fullRoundOverARealSocket() throws Exception {
        ClientRegistry registry = new ClientRegistry();
        Recorder recorder = new Recorder();
        PokerServer server = startServer(registry, recorder);
        try (TestClient alex = new TestClient(server.getLocalPort())) {
            alex.send("JOIN|alex");
            assertEquals("WELCOME|101", alex.read());
            assertEquals("STATE|AWAITING_BET|0|0|0", alex.read());
            alex.send("BET|10|5");
            assertTrue(alex.read().startsWith("CARDS|"));
            assertEquals("STATE|AWAITING_DECISION|0|10|5", alex.read());
            alex.send("PLAY");
            assertTrue(alex.read().startsWith("RESULT|"));
            alex.send("NEW_ROUND");
            assertTrue(alex.read().startsWith("STATE|AWAITING_BET|"));
            alex.send("QUIT");
            assertEquals("GOODBYE", alex.read());
            assertNull(alex.read());         // the server closes the connection after "GOODBYE"
            waitFor(() -> registry.size() == 0);
            assertEquals(List.of("alex"), recorder.left);
        } finally {
            server.stop();
        }
    }

    @Test
    void badInputNeverKillsTheServerOrTheConnection() throws Exception {
        ClientRegistry registry = new ClientRegistry();
        Recorder recorder = new Recorder();
        PokerServer server = startServer(registry, recorder);
        try (TestClient c = new TestClient(server.getLocalPort())) {
            c.send("hello there");
            assertTrue(c.read().startsWith("ERROR|MALFORMED"));
            c.send("BET|10|5");
            assertTrue(c.read().startsWith("ERROR|NOT_JOINED"));
            c.send("JOIN|bad name!");
            assertTrue(c.read().startsWith("ERROR|BAD_NAME"));
            assertNull(c.read());       // a failed JOIN closes the connection
        }
        try (TestClient c = new TestClient(server.getLocalPort())) {  // the server still works afterwards
            c.send("JOIN|bea");
            assertTrue(c.read().startsWith("WELCOME|"));
            assertTrue(c.read().startsWith("STATE|"));      // every successful JOIN is followed by the first state
            c.send("X".repeat(2000));                  // an absurdly long line
            assertTrue(c.read().startsWith("ERROR|MALFORMED"));
            c.send("DANCE");
            assertTrue(c.read().startsWith("ERROR|UNKNOWN_COMMAND"));
        } finally {
            server.stop();
        }
        assertTrue(recorder.errors.size() >= 3);
    }

    @Test
    void duplicateNameIsRejected() throws Exception {
        ClientRegistry registry = new ClientRegistry();
        PokerServer server = startServer(registry, new Recorder());
        try (TestClient first = new TestClient(server.getLocalPort());
             TestClient second = new TestClient(server.getLocalPort())) {
            first.send("JOIN|alex");
            assertTrue(first.read().startsWith("WELCOME|"));
            second.send("JOIN|ALEX");
            assertTrue(second.read().startsWith("ERROR|NAME_TAKEN"));
            assertEquals(1, registry.size());
        } finally {
            server.stop();
        }
    }

    @Test
    void threeClientsPlayIndependentlyAndOneCanLeave() throws Exception {
        ClientRegistry registry = new ClientRegistry();
        Recorder recorder = new Recorder();
        PokerServer server = startServer(registry, recorder);
        try (TestClient a = new TestClient(server.getLocalPort());
             TestClient b = new TestClient(server.getLocalPort());
             TestClient c = new TestClient(server.getLocalPort())) {
            a.send("JOIN|ann"); b.send("JOIN|bob"); c.send("JOIN|cy");
            a.read(); a.read(); b.read(); b.read(); c.read(); c.read();
            waitFor(() -> registry.size() == 3);

            a.send("BET|5|0"); b.send("BET|25|25"); c.send("BET|10|5");
            for (TestClient t : List.of(a, b, c)) {
                assertTrue(t.read().startsWith("CARDS|"));
                assertTrue(t.read().startsWith("STATE|AWAITING_DECISION"));
            }
            a.send("PLAY"); b.send("FOLD");
            assertTrue(a.read().startsWith("RESULT|"));
            assertTrue(b.read().startsWith("RESULT|FOLDED"));

            b.close();              // bob drops without QUIT
            waitFor(() -> registry.size() == 2);
            c.send("FOLD");              // the others keep playing
            assertTrue(c.read().startsWith("RESULT|"));
            assertTrue(recorder.left.contains("bob"));
        } finally {
            server.stop();
        }
    }

    @Test
    void stoppingTheServerClosesEveryClientConnection() throws Exception {
        ClientRegistry registry = new ClientRegistry();
        PokerServer server = startServer(registry, new Recorder());
        try (TestClient a = new TestClient(server.getLocalPort())) {
            a.send("JOIN|ann");
            a.read();
            a.read();
            server.stop();
            assertNull(a.read());   // end of stream = connection loss as the client sees it
            waitFor(() -> registry.size() == 0);
        }
    }
}
