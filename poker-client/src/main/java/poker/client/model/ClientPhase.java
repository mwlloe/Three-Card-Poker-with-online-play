package poker.client.model;

// the stage the CLIENT thinks the game is in. it only decides which controls are enabled and which screen is shown
// the SERVER decides what is really allowed, so a wrong guess here just gets an ERROR back
public enum ClientPhase {
    DISCONNECTED,          // no connection and also the very first state
    CONNECTING,            // socket opening / waiting for WELCOME 
    AWAITING_BET,          // server is waiting for BET
    WAITING_FOR_SERVER,    // a request was sent and the reply has not arrived yet, so every action is disabled
    AWAITING_DECISION,     // cards are dealt, server is waiting for PLAY or FOLD
    ROUND_OVER;            // RESULT received

    // maps the phase text of a STATE message. returns null for a name this client does not know
    public static ClientPhase fromWire(String name) {
        return switch (name) {
            case "AWAITING_BET" -> AWAITING_BET;
            case "AWAITING_DECISION" -> AWAITING_DECISION;
            case "ROUND_OVER" -> ROUND_OVER;
            default -> null;
        };
    }
}
