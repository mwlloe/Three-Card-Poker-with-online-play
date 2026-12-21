package poker.protocol;

/**
every constant that both programs must agree on: message names, error codes, phase names, limits keeping them in one class
means the server and the client can never drift apart on a spelling the full wire format is documented in docs/"Text Translation(protocols).md"
 */
public final class Protocol {
    private Protocol() { }

    // ------------------------------------------------------------------ networking defaults and limits
    public static final int DEFAULT_PORT = 5000;
    public static final int MIN_PORT = 1024;
    public static final int MAX_PORT = 65535;
    public static final int FIRST_CLIENT_ID = 101;
    public static final int MAX_LINE_LENGTH = 512;    // a longer line is rejected as malformed
    public static final String NAME_REGEX = "[A-Za-z0-9_]{1,16}";

    public static final char FIELD_SEPARATOR = '|';
    public static final String CARD_SEPARATOR = ",";

    // ------------------------------------------------------------------ client -> server
    public static final String JOIN = "JOIN";
    public static final String BET = "BET";
    public static final String PLAY = "PLAY";
    public static final String FOLD = "FOLD";
    public static final String NEW_ROUND = "NEW_ROUND";
    public static final String QUIT = "QUIT";

    // ------------------------------------------------------------------ server -> client
    public static final String WELCOME = "WELCOME";
    public static final String CARDS = "CARDS";
    public static final String STATE = "STATE";
    public static final String RESULT = "RESULT";
    public static final String ERROR = "ERROR";
    public static final String GOODBYE = "GOODBYE";

    // ------------------------------------------------------------------ phase names used in "STATE" messages
    public static final String PHASE_AWAITING_BET = "AWAITING_BET";
    public static final String PHASE_AWAITING_DECISION = "AWAITING_DECISION";
    public static final String PHASE_ROUND_OVER = "ROUND_OVER";

    // ------------------------------------------------------------------ error codes used in "ERROR" messages
    public static final String ERR_MALFORMED = "MALFORMED";
    public static final String ERR_UNKNOWN_COMMAND = "UNKNOWN_COMMAND";
    public static final String ERR_NOT_JOINED = "NOT_JOINED";
    public static final String ERR_ALREADY_JOINED = "ALREADY_JOINED";
    public static final String ERR_BAD_NAME = "BAD_NAME";
    public static final String ERR_NAME_TAKEN = "NAME_TAKEN";
    public static final String ERR_BAD_PHASE = "BAD_PHASE";
    public static final String ERR_BAD_WAGER = "BAD_WAGER";
    public static final String ERR_INTERNAL = "INTERNAL";

    // ------------------------------------------------------------------ wager limits
    // the server enforces these, the client copies them only so it can stop obvious typing mistakes before they are sent
    public static final int MIN_WAGER = 5;
    public static final int MAX_WAGER = 25;
    public static final int WAGER_STEP = 5;
}
