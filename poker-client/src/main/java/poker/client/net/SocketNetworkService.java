package poker.client.net;

import poker.protocol.Message;
import poker.protocol.Protocol;
import poker.protocol.ProtocolException;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
worker threads, daemon threads, so they never keep the program 'alive':
> client-connect   opens the socket then starts the other two and ends
> client-reader    blocks on readLine() and reports every message to the listener
> client-writer    blocks on the outbox queue and writes each line to the socket

one Connection object per attempt, so a late callback from an old attempt can never mix with a new one
 */
public class SocketNetworkService implements NetworkService {
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int GOODBYE_WAIT_MS = 1000;
    private static final String STOP = "\u0000stop";                  // marker that ends the writer thread

    private volatile NetworkListener listener = new NetworkListener() {
        @Override public void onConnectFailed(String reason) { }
        @Override public void onMessage(Message message) { }
        @Override public void onDisconnected(String reason) { }
    };
    private volatile Connection current;

    @Override
    public void setListener(NetworkListener listener) {
        this.listener = listener;
    }

    @Override
    public void connect(String host, int port, String name) {
        Connection connection = new Connection(host, port, name);
        Connection old = current;
        current = connection;
        if (old != null) {
            old.shutdown();                                           // drop a previous attempt, if any
        }
        startDaemon(connection::open, "client-connect");
    }

    @Override
    public void send(Message message) {
        Connection connection = current;
        if (connection != null && !connection.closing) {
            connection.outbox.offer(message.toWire());                // non blocking: the queue is unbounded
        }
    }

    @Override
    public void disconnect() {
        Connection connection = current;
        if (connection != null) {
            connection.closeGracefully();
        }
    }

    @Override
    public boolean isConnected() {
        Connection connection = current;
        return connection != null && connection.established && !connection.closing;
    }

    private static void startDaemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    // ====================================================================== one connection attempt
    private final class Connection {
        private final String host;
        private final int port;
        private final String name;
        private final Socket socket = new Socket();           // created unconnected so disconnect() can cancel connect()
        private final BlockingQueue<String> outbox = new LinkedBlockingQueue<>();
        private final AtomicBoolean reported = new AtomicBoolean();   // makes sure the listener is told about an ending only once
        private volatile boolean closing;                    // true once user decided to close
        private volatile boolean established;

        Connection(String host, int port, String name) {
            this.host = host;
            this.port = port;
            this.name = name;
        }

        // runs on the client-connect thread
        void open() {
            BufferedReader in;
            BufferedWriter out;
            try {
                socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
                in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                if (!closing) {                    // closing means the user cancelled, nothing to report
                    reportConnectFailure(e);
                }
                shutdown();
                return;
            }
            established = true;
            outbox.offer(Message.of(Protocol.JOIN, name).toWire());        // the first thing every client says
            startDaemon(() -> writeLoop(out), "client-writer");
            startDaemon(() -> readLoop(in), "client-reader");
        }

        // runs on the client-reader thread
        private void readLoop(BufferedReader in) {
            try {
                String line;
                while ((line = in.readLine()) != null) {              // blocks here
                    try {
                        Message message = Message.parse(line);
                        listener.onMessage(message);
                        if (Protocol.GOODBYE.equals(message.type())) {
                            closing = true;                           // the server confirmed our QUIT
                            break;
                        }
                    } catch (ProtocolException ignored) {
                        // a damaged line from the server is skipped, one bad line should not end the session
                    }
                }
                if (!closing) {
                    reportLost("EOF: the server closed the connection");
                }
            } catch (IOException e) {
                if (!closing) {
                    reportLost("connection error: " + e.getMessage());
                }
            } finally {
                shutdown();
            }
        }

        // runs on the client-writer thread
        private void writeLoop(BufferedWriter out) {
            try {
                while (true) {
                    String line = outbox.take();  // blocks here
                    if (STOP.equals(line)) {
                        break;
                    }
                    out.write(line);
                    out.write('\n');
                    out.flush();
                }
            } catch (IOException e) {
                if (!closing) {
                    reportLost("write error: " + e.getMessage());
                }
                shutdown();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        // user asked to disconnect: say QUIT, give the server a moment to answer GOODBYE, then close
        void closeGracefully() {
            if (!established) {
                shutdown();      // still connecting: just cancel
                return;
            }
            closing = true;
            outbox.offer(Message.of(Protocol.QUIT).toWire());
            startDaemon(() -> {
                try {
                    Thread.sleep(GOODBYE_WAIT_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                shutdown();
            }, "client-closer");
        }

        void shutdown() {
            closing = true;
            try {
                socket.close();
            } catch (IOException ignored) {
                // the socket is being thrown away anyway
            }
            outbox.offer(STOP);
        }

        private void reportLost(String reason) {
            if (reported.compareAndSet(false, true)) {
                listener.onDisconnected(reason);
            }
        }

        // turns a Java exception into the short errno style text shown on the Connect screen
        private void reportConnectFailure(IOException e) {
            String reason;
            if (e instanceof ConnectException) {
                reason = "ECONNREFUSED: nothing is listening on " + host + ":" + port + ". Is dealerd running?";
            } else if (e instanceof SocketTimeoutException) {
                reason = "ETIMEDOUT: no answer from " + host + ":" + port + " after " + (CONNECT_TIMEOUT_MS / 1000) + " s";
            } else if (e instanceof UnknownHostException) {
                reason = "EUNKNOWN_HOST: cannot find a host named " + host;
            } else if (e instanceof NoRouteToHostException) {
                reason = "EHOSTUNREACH: no route to " + host;
            } else {
                reason = "EIO: " + e.getMessage();
            }
            if (reported.compareAndSet(false, true)) {
                listener.onConnectFailed(reason);
            }
        }
    }
}
