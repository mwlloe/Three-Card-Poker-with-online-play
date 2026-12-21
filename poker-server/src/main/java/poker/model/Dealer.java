package poker.model;

import java.util.ArrayList;

/**
 * the dealer owns the deck and deals three-card hands
 * the dealers own hand is kept here too
 */
public class Dealer {
    public static final int HAND_SIZE = 3;

    private final Deck deck = new Deck();
    private ArrayList<Card> hand = new ArrayList<>();

    // takes three cards off the deck and returns them as a NEW list
    public ArrayList<Card> dealHand() {
        if (deck.size() < HAND_SIZE) {
            throw new IllegalStateException("Not enough cards left to deal a hand (" + deck.size() + ")");
        }
        ArrayList<Card> dealt = new ArrayList<>();
        for (int i = 0; i < HAND_SIZE; i++) {
            dealt.add(deck.draw());
        }
        return dealt;
    }

    // new round: fresh, shuffled 52-card deck and an empty dealer hand
    public void startNewRound() {
        deck.reset();
        deck.shuffle();
        hand = new ArrayList<>();
    }

    public Deck getDeck() { return deck; }
    public ArrayList<Card> getHand() { return hand; }
    public void setHand(ArrayList<Card> hand) { this.hand = hand; }
}
