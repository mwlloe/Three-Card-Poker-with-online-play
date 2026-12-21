package poker.client.net;

import poker.protocol.Message;

// how a NetworkService reports what happens on the network

public interface NetworkListener {
    // the socket could not be opened, reason is already readable, i.e. "ECONNREFUSED: ..."
    void onConnectFailed(String reason);

    // one valid message arrived from the server
    void onMessage(Message message);

    // an open connection ended without the user asking for it
    void onDisconnected(String reason);
}
