package poker.model;

import java.util.Objects;

/**
 * A playing card
 *   suit : 'C' clubs, 'D' diamonds, 'H' hearts, 'S' spades
 *   value: 2-14  (Jack = 11, Queen = 12, King = 13, Ace = 14)
 */
public class Card {
    private final char suit;
    private final int value;

    public Card(char suit, int value) {
        if ("CDHS".indexOf(suit) < 0) {
            throw new IllegalArgumentException("Suit must be C, D, H or S but was " + suit);
        }
        if (value < 2 || value > 14) {
            throw new IllegalArgumentException("Value must be 2-14 but was " + value);
        }
        this.suit = suit;
        this.value = value;
    }

    public char getSuit() { return suit; }
    public int getValue() { return value; }

    public boolean isRed() { return suit == 'H' || suit == 'D'; }

    // "2" throiugh "10", "J", "Q", "K", "A" these are handy for card labels
    public String rankSymbol() {
        return switch (value) {
            case 11 -> "J";
            case 12 -> "Q";
            case 13 -> "K";
            case 14 -> "A";
            default -> Integer.toString(value);
        };
    }

    public String suitSymbol() {
        return switch (suit) {
            case 'C' -> "♣";
            case 'D' -> "♦️";
            case 'H' -> "♥️";
            default -> "♠️";
        };
    }

    @Override public String toString() { return rankSymbol() + suitSymbol(); }

    @Override public boolean equals(Object o) {
        return o instanceof Card c && c.suit == suit && c.value == value;
    }

    @Override public int hashCode() { return Objects.hash(suit, value); }
}
