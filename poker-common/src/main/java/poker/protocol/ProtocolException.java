package poker.protocol;

/**
thrown when a line received from the network is not a valid protocol message
it is a checked exception on purpose, so every caller has to decide what to do with bad input
 */
public class ProtocolException extends Exception {
    private static final long serialVersionUID = 1L;

    public ProtocolException(String reason) {
        super(reason);
    }
}
