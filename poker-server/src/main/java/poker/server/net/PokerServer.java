package poker.server.net;

import poker.server.ServerEventListener;
import poker.server.game.GameCoordinator;
import poker.server.registry.ClientRegistry;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
the socket server: one accept thread waits for connections and gives every client its own ClientHandler thread
start() and stop() are called from a worker thread by the window

shared state in this class:
   running        -> volatile flag, written by the thread that calls stop(), read by the accept thread
   serverSocket   -> closed by stop() so the blocking accept() call ends
   handlers       -> concurrent set of live handlers
 */
public class PokerServer {
    private final ClientRegistry registry;
    private final GameCoordinator coordinator;
    private final ServerEventListener listener;
    private final Set<ClientHandler> handlers = ConcurrentHashMap.newKeySet();

    private volatile boolean running;
    private ServerSocket serverSocket;
    private ExecutorService pool;
    private Thread acceptThread;

    public PokerServer(ClientRegistry registry, GameCoordinator coordinator, ServerEventListener listener) {
        this.registry = registry;
        this.coordinator = coordinator;
        this.listener = listener;
    }

    // opens the port and starts accepting. port 0 means "any free port"
    public synchronized void start(int port) throws IOException {
        if (running) {
            throw new IllegalStateException("The server is already running");
        }
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);       // lets the port be reused right after a stop
        socket.bind(new InetSocketAddress(port));
        serverSocket = socket;

        AtomicInteger counter = new AtomicInteger(1);
        pool = Executors.newCachedThreadPool(task -> {
            Thread t = new Thread(task, "client-handler-" + counter.getAndIncrement());
            t.setDaemon(true);         // never keeps the JVM alive after the window closes
            return t;
        });
        running = true;
        acceptThread = new Thread(this::acceptLoop, "accept-thread");
        acceptThread.setDaemon(true);
        acceptThread.start();
        listener.onGameEvent("server started, listening on port " + socket.getLocalPort());
    }

    // closes the port and every client connection. clients see this as a lost connection
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        try {
            serverSocket.close();      // makes accept() throw, which ends the accept loop
        } catch (IOException e) {
            listener.onError("error while closing the server socket: " + e.getMessage());
        }
        for (ClientHandler handler : handlers) {
            handler.close();         // makes each blocked readLine() end
        }
        pool.shutdown();
        try {
            if (!pool.awaitTermination(2, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
            acceptThread.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        listener.onGameEvent("server stopped");
    }

    public boolean isRunning() { return running; }

    public synchronized int getLocalPort() {
        return serverSocket == null ? -1 : serverSocket.getLocalPort();
    }

    // runs on the accept thread
    private void acceptLoop() {
        while (running) {
            try {
                Socket client = serverSocket.accept();    // blocks here
                ClientHandler handler = new ClientHandler(client, registry, coordinator, listener, this);
                handlers.add(handler);
                pool.execute(handler);
            } catch (IOException e) {
                if (running) {
                    listener.onError("accept failed: " + e.getMessage());
                    pause(100);   // avoid an error loop
                }
            } catch (RuntimeException e) {
                // for example the pool was shut down between the running check and execute()
                if (running) {
                    listener.onError("could not start a client handler: " + e);
                }
            }
        }
    }

    // called by a handler when it is completely finished
    void handlerFinished(ClientHandler handler) {
        handlers.remove(handler);
    }

    private static void pause(int millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
