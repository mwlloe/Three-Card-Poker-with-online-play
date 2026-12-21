package poker.protocol;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
one protocol message: a type followed by zero or more arguments, written as one text line
   TYPE -> arg1 -> arg2 > ..   
    > the end of the line is the message boundary
immutable, so it can be handed from one thread to another without any locking
this exact class is used by both programs
 */
public final class Message {
    private static final int MAX_FREE_TEXT = 200;

    private final String type;
    private final List<String> args;

    private Message(String type, List<String> args) {
        if (type == null || !type.matches("[A-Z_]+")) {
            throw new IllegalArgumentException("Message type must be upper case letters or _ but was " + type);
        }
        for (String arg : args) {
            if (arg.indexOf(Protocol.FIELD_SEPARATOR) >= 0 || arg.indexOf('\n') >= 0 || arg.indexOf('\r') >= 0) {
                throw new IllegalArgumentException("Message argument contains a reserved character: " + arg);
            }
        }
        this.type = type;
        this.args = Collections.unmodifiableList(new ArrayList<>(args));
    }

    // builds a message from any values, i.e. Message.of("BET", 10, 5)
    public static Message of(String type, Object... values) {
        List<String> list = new ArrayList<>();
        for (Object value : values) {
            list.add(String.valueOf(value));
        }
        return new Message(type, list);
    }

    // ERROR -> code -> text the text is cleaned first so it can never break the line format
    public static Message error(String code, String text) {
        return of(Protocol.ERROR, code, sanitize(text));
    }

    // replaces the characters that are reserved by the format and cuts very long text
    public static String sanitize(String text) {
        String clean = String.valueOf(text).replace('|', '/').replace('\r', ' ').replace('\n', ' ');
        return clean.length() > MAX_FREE_TEXT ? clean.substring(0, MAX_FREE_TEXT) : clean;
    }

    /**
     * turns one received line into a Message
     * @throws ProtocolException when the line is empty, too long, or has a bad type
     */
    public static Message parse(String line) throws ProtocolException {
        if (line == null) {
            throw new ProtocolException("no line");
        }
        if (line.endsWith("\r")) {
            line = line.substring(0, line.length() - 1);   // takes care of CRLF line endings
        }
        if (line.isBlank()) {
            throw new ProtocolException("empty message");
        }
        if (line.length() > Protocol.MAX_LINE_LENGTH) {
            throw new ProtocolException("message is longer than " + Protocol.MAX_LINE_LENGTH + " characters");
        }
        String[] parts = line.split("\\|", -1);       // -1 keeps empty trailing fields
        if (!parts[0].matches("[A-Z_]+")) {
            throw new ProtocolException("message type must be upper case letters");
        }
        List<String> rest = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            rest.add(parts[i]);
        }
        return new Message(parts[0], rest);
    }

    public String type() { return type; }
    public int argCount() { return args.size(); }
    public List<String> args() { return args; }

    public String arg(int index) {
        return args.get(index);
    }

    // argument as a whole number. a bad number is a protocol error, not a crash
    public int intArg(int index) throws ProtocolException {
        try {
            return Integer.parseInt(args.get(index).trim());
        } catch (NumberFormatException e) {
            throw new ProtocolException("argument " + (index + 1) + " is not a whole number");
        }
    }

    // the exact text that goes on the wire thing
    public String toWire() {
        StringBuilder sb = new StringBuilder(type);
        for (String arg : args) {
            sb.append(Protocol.FIELD_SEPARATOR).append(arg);
        }
        return sb.toString();
    }

    @Override public String toString() { return toWire(); }

    @Override public boolean equals(Object o) {
        return o instanceof Message m && m.type.equals(type) && m.args.equals(args);
    }

    @Override public int hashCode() { return Objects.hash(type, args); }
}
