package poker.client.model;

import poker.protocol.ProtocolException;

/**
a card as the client knows it: just two pieces of text to draw. no value no rank logic
wire form is rank + suit letter, ie "QS", "10H", "7C"
 */
public record CardView(String rank, char suit) {

    public static CardView fromWire(String text) throws ProtocolException {
        if (text == null || text.length() < 2 || "CDHS".indexOf(text.charAt(text.length() - 1)) < 0) {
            throw new ProtocolException("bad card: " + text);
        }
        return new CardView(text.substring(0, text.length() - 1), text.charAt(text.length() - 1));
    }

    public boolean isRed() {
        return suit == 'H' || suit == 'D';
    }

    public String suitSymbol() {
        return switch (suit) {
            case 'C' -> "♣";
            case 'D' -> "♦️";
            case 'H' -> "♥️";
            default -> "♠️";
        };
    }

    // "Queen of hearts" - for screen readers
    public String describe() {
        String name = switch (rank) {
            case "J" -> "Jack";
            case "Q" -> "Queen";
            case "K" -> "King";
            case "A" -> "Ace";
            default -> rank;
        };
        String suitName = switch (suit) {
            case 'C' -> "clubs";
            case 'D' -> "diamonds";
            case 'H' -> "hearts";
            default -> "spades";
        };
        return name + " of " + suitName;
    }
}
