package poker.client.net;

import poker.protocol.Message;

/**
everything the screens may ask of the network. every method returns immediately and none of them blocks, so they are safe to call
from the JavaFX thread. the real work happens on worker threads
 */
public interface NetworkService {
    // starts connecting, sends JOIN, name once connected. the outcome arrives through the NetworkListener
    void connect(String host, int port, String name);

    // queues a message for sending
    void send(Message message);

    // sends QUIT, waits briefly for GOODBYE, then closes. also cancels a connect attempt that is still running
    void disconnect();

    boolean isConnected();

    void setListener(NetworkListener listener);
}
