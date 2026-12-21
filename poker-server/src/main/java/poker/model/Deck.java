package poker.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * standard 52-card deck: 4 suits, values 2 through 14.
 * no JavaFX in this class, so it can be unit tested fairly quickly
 */
public class Deck {
    private static final char[] SUITS = {'C', 'D', 'H', 'S'};

    private final ArrayList<Card> cards = new ArrayList<>();

    public Deck() {
        reset();
    }

    // rebuilds a full, ordered 52-card deck. throws away whatever was left
    public void reset() {
        cards.clear();
        for (char suit : SUITS) {
            for (int value = 2; value <= 14; value++) {
                cards.add(new Card(suit, value));
            }
        }
    }

    // shuffles the cards that are currently in the deck
    public void shuffle() {
        Collections.shuffle(cards);
    }

    // same as shuffle() but repeatable: the same seed always gives the same order (mainly made this for better testing)
    public void shuffle(Random random) {
        Collections.shuffle(cards, random);
    }

    // removes and returns the top card. an empty deck is a programming error, so it throws
    public Card draw() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("The deck is empty");
        }
        return cards.remove(cards.size() - 1);
    }

    public int size() { return cards.size(); }

    // read-only view, so tests (and the UI) can look but not change the deck
    public List<Card> getCards() { return Collections.unmodifiableList(cards); }
}
