package poker.server;

import poker.server.registry.ClientInfo;

/**
The Core... how the server's worker threads tell the outside world what is happening

!! IMPORTANT: these methods are called from many different threads, butnever from the JavaFX thread
> an implementation that touches JavaFX controls has to use Platform.runLater()
> every method is default and empty so a test can override only the ones it cares about
 */
public interface ServerEventListener {
    default void onClientJoined(ClientInfo client) { }

    default void onClientLeft(ClientInfo client) { }

    // a clients status or round count changed
    default void onClientUpdated(ClientInfo client) { }

    // connections, bets, results
    default void onGameEvent(String text) { }

    // network and protocol problems: malformed lines, rejected requests, broken connections
    default void onError(String text) { }
}
