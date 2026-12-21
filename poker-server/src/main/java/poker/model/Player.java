package poker.model;

import java.util.ArrayList;

/**
 * one player: hand, three wagers, decision, and cumulative winnings
 * just data. rules live in ThreeCardLogic and GameService
 */
public class Player {
    public enum Decision { NONE, PLAY, FOLD }

    private ArrayList<Card> hand = new ArrayList<>();
    private int anteBet;
    private int pairPlusBet;
    private int playBet;
    private int totalWinnings;
    private Decision decision = Decision.NONE;

    public ArrayList<Card> getHand() { return hand; }
    public void setHand(ArrayList<Card> hand) { this.hand = hand; }

    public int getAnteBet() { return anteBet; }
    public void setAnteBet(int anteBet) { this.anteBet = anteBet; }

    public int getPairPlusBet() { return pairPlusBet; }
    public void setPairPlusBet(int pairPlusBet) { this.pairPlusBet = pairPlusBet; }

    public int getPlayBet() { return playBet; }
    public void setPlayBet(int playBet) { this.playBet = playBet; }

    public int getTotalWinnings() { return totalWinnings; }
    public void setTotalWinnings(int totalWinnings) { this.totalWinnings = totalWinnings; }
    public void addWinnings(int amount) { this.totalWinnings += amount; }

    public Decision getDecision() { return decision; }
    public void setDecision(Decision decision) { this.decision = decision; }

    // clears everything for a new round but keeps the cumulative winnings
    public void resetForNextRound() {
        hand = new ArrayList<>();
        anteBet = 0;
        pairPlusBet = 0;
        playBet = 0;
        decision = Decision.NONE;
    }
}
