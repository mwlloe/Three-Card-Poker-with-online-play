package poker.service;

import java.util.List;

/**
 * everything the Results screen needs, so the controller never calculates anything itself
 * amounts are signed: +10 = won $10, -5 = lost $5, 0 = push (returned) or not placed
 */
public record RoundResult(boolean dealerQualifies, int dealerRank, List<PlayerResult> players) {

    // how the players Ante/Play bets ended. Pair Plus is separate, it ignores the dealer
    public enum Outcome {
        WIN, LOSS, PUSH, FOLDED, DEALER_DID_NOT_QUALIFY
    }

    public record PlayerResult(int playerNumber,          // 1 or 2
                               Outcome outcome,
                               int handRank,
                               int anteBet, int playBet, int pairPlusBet,
                               int anteResult, int playResult, int pairPlusResult,
                               int totalWinnings) {        // cumulative, AFTER this round

        public boolean folded() { return outcome == Outcome.FOLDED; }

        public int roundTotal() { return anteResult + playResult + pairPlusResult; }
    }
}
