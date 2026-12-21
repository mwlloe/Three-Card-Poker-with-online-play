package poker.logic;

import poker.model.Card;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * all game-rule and payout calculations live here (rent-free). No JavaFX, no state; plain static methods,
 * so every rule can be unit tested without opening a window
 *
 * return-value conventions:
 *   evalHand      0 = high card, 1 = straight flush, 2 = three of a kind, 3 = straight, 4 = flush, 5 = pair
 *   compareHands  0 = tie,       1 = dealer wins,   2 = player wins
 *   evalPPWinnings  the amount WON (bet x multiplier); 0 when the hand does not pay
 *
 * hand strength, best to worst: Straight Flush, Three of a Kind, Straight, Flush, Pair, High Card
 *
 * Decisions made here (each one is covered by a test):
 *   - A-2-3 IS a straight (the lowest one, 3-high) and Q-K-A is the highest. K-A-2 is NOT a straight
 *   - Tie-breaks inside a category: straights compare their top card (A-2-3 counts as 3), three of a kind
 *     compares the value, a pair compares the pair then the kicker, flush / high card compare all three
 *     cards from highest to lowest. Suits never break a tie
 *   - Pair Plus is judged on the player's hand only (the dealer is ignored :'c )
 */
public final class ThreeCardLogic {

    public static final int HIGH_CARD = 0;
    public static final int STRAIGHT_FLUSH = 1;
    public static final int THREE_OF_A_KIND = 2;
    public static final int STRAIGHT = 3;
    public static final int FLUSH = 4;
    public static final int PAIR = 5;

    public static final int TIE = 0;
    public static final int DEALER_WINS = 1;
    public static final int PLAYER_WINS = 2;

    private static final int QUEEN = 12;

    private ThreeCardLogic() { }

    // classifies a 3-card hand
    public static int evalHand(ArrayList<Card> hand) {
        int[] v = valuesHighToLow(hand);
        boolean flush = hand.get(0).getSuit() == hand.get(1).getSuit()
                && hand.get(1).getSuit() == hand.get(2).getSuit();
        boolean three = v[0] == v[1] && v[1] == v[2];
        boolean pair = v[0] == v[1] || v[1] == v[2];
        boolean straight = isStraight(v);

        if (straight && flush) return STRAIGHT_FLUSH;
        if (three) return THREE_OF_A_KIND;
        if (straight) return STRAIGHT;
        if (flush) return FLUSH;
        if (pair) return PAIR;
        return HIGH_CARD;
    }

    /**
     * Pair Plus winnings: Straight Flush 40:1, Three of a Kind 30:1, Straight 6:1, Flush 3:1, Pair 1:1
     * Returns the amount won (bet x multiplier) or 0 when the hand does not pay
     */
    public static int evalPPWinnings(ArrayList<Card> hand, int bet) {
        if (bet < 0) {
            throw new IllegalArgumentException("A bet cannot be negative: " + bet);
        }
        int multiplier = switch (evalHand(hand)) {
            case STRAIGHT_FLUSH -> 40;
            case THREE_OF_A_KIND -> 30;
            case STRAIGHT -> 6;
            case FLUSH -> 3;
            case PAIR -> 1;
            default -> 0;
        };
        return bet * multiplier;
    }

    // 0 = tie, 1 = dealer wins, 2 = player wins
    public static int compareHands(ArrayList<Card> dealer, ArrayList<Card> player) {
        int dealerRank = evalHand(dealer);
        int playerRank = evalHand(player);
        int dealerStrength = strength(dealerRank);
        int playerStrength = strength(playerRank);
        if (dealerStrength != playerStrength) {
            return dealerStrength > playerStrength ? DEALER_WINS : PLAYER_WINS;
        }
        int[] dealerKey = tieBreakKey(dealer, dealerRank);
        int[] playerKey = tieBreakKey(player, playerRank);
        for (int i = 0; i < dealerKey.length; i++) {
            if (dealerKey[i] != playerKey[i]) {
                return dealerKey[i] > playerKey[i] ? DEALER_WINS : PLAYER_WINS;
            }
        }
        return TIE;
    }

    // the dealer needs Queen-high or better: any pair (or better) qualifies, otherwise the top card must be Q, K or A
    public static boolean dealerQualifies(ArrayList<Card> dealerHand) {
        if (evalHand(dealerHand) != HIGH_CARD) {
            return true;
        }
        return valuesHighToLow(dealerHand)[0] >= QUEEN;
    }

    // readable name for the Results screen
    public static String handName(int handRank) {
        return switch (handRank) {
            case STRAIGHT_FLUSH -> "Straight Flush";
            case THREE_OF_A_KIND -> "Three of a Kind";
            case STRAIGHT -> "Straight";
            case FLUSH -> "Flush";
            case PAIR -> "Pair";
            case HIGH_CARD -> "High Card";
            default -> throw new IllegalArgumentException("Unknown hand rank: " + handRank);
        };
    }

    // ------------------------------------------------------------------ helpers
    // bigger = better
    private static int strength(int rank) {
        return switch (rank) {
            case STRAIGHT_FLUSH -> 6;
            case THREE_OF_A_KIND -> 5;
            case STRAIGHT -> 4;
            case FLUSH -> 3;
            case PAIR -> 2;
            default -> 1;
        };
    }

    // card values sorted from highest to lowest; also checks that this really is a 3-card hand
    private static int[] valuesHighToLow(ArrayList<Card> hand) {
        if (hand == null || hand.size() != 3) {
            throw new IllegalArgumentException("A hand must have exactly 3 cards");
        }
        int[] v = new int[3];
        for (int i = 0; i < 3; i++) {
            v[i] = hand.get(i).getValue();
        }
        Arrays.sort(v);                                  // ascending
        return new int[]{v[2], v[1], v[0]};              // descending
    }

    // consecutive values, or the A-2-3 "wheel". needs three DIFFERENT values, so pairs never count
    private static boolean isStraight(int[] v) {
        boolean consecutive = v[0] - 1 == v[1] && v[1] - 1 == v[2];
        boolean wheel = v[0] == 14 && v[1] == 3 && v[2] == 2;
        return consecutive || wheel;
    }

    // values to compare, most important first, when two hands are in the same category
    private static int[] tieBreakKey(ArrayList<Card> hand, int rank) {
        int[] v = valuesHighToLow(hand);
        switch (rank) {
            case STRAIGHT_FLUSH:
            case STRAIGHT:
                return new int[]{(v[0] == 14 && v[1] == 3) ? 3 : v[0]};   // A-2-3 is the lowest straight
            case THREE_OF_A_KIND:
                return new int[]{v[0]};
            case PAIR:
                // sorted high to low: either X X k (pair first) or k X X (pair last)
                return v[0] == v[1] ? new int[]{v[0], v[2]} : new int[]{v[1], v[0]};
            default:                                                       // flush and high card
                return v;
        }
    }
}
