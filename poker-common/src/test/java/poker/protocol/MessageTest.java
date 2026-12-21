package poker.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

// tests for the wire format shared by the server and the client
class MessageTest {

    @Test
    void toWireAndParseRoundTrip() throws ProtocolException {
        Message bet = Message.of(Protocol.BET, 10, 5);
        assertEquals("BET|10|5", bet.toWire());
        assertEquals(bet, Message.parse("BET|10|5"));
        assertEquals(2, bet.argCount());
        assertEquals(10, bet.intArg(0));
    }

    @Test
    void messageWithoutArguments() throws ProtocolException {
        Message play = Message.parse("PLAY");
        assertEquals("PLAY", play.type());
        assertEquals(0, play.argCount());
    }

    @Test
    void crlfLineEndingIsAccepted() throws ProtocolException {
        assertEquals("QUIT", Message.parse("QUIT\r").type());
    }

    @Test
    void badLinesAreRejected() {
        assertRejected(null);
        assertRejected("");
        assertRejected("   ");
        assertRejected("bet|10|5");          // lower case type
        assertRejected("|10");                // missing type
        assertRejected("BET 10 5");             // wrong separator
        assertRejected("X".repeat(Protocol.MAX_LINE_LENGTH + 1));
    }

    @Test
    void nonNumericArgumentIsAProtocolErrorNotACrash() throws ProtocolException {
        Message m = Message.parse("BET|ten|5");
        try {
            m.intArg(0);
            fail("expected a ProtocolException");
        } catch (ProtocolException expected) {
            assertFalse(expected.getMessage().isEmpty());
        }
    }

    @Test
    void errorTextCannotBreakTheLineFormat() {
        Message error = Message.error("BAD_WAGER", "a|b\nc");
        assertEquals("ERROR|BAD_WAGER|a/b c", error.toWire());
    }

    private static void assertRejected(String line) {
        try {
            Message.parse(line);
            fail("should have been rejected: " + line);
        } catch (ProtocolException expected) {
            // good
        }
    }
}
