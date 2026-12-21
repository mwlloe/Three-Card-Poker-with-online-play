package poker.client.model;

import poker.protocol.Message;
import poker.protocol.ProtocolException;

/**
the numbers of one finished round exactly as the server sent them in RESULT. nothing is calculated here amounts are signed: 
+10 = won, -5 = lost, 0 = returned or not placed
 */
public record RoundResultView(String outcome, String dealerRank, boolean dealerQualifies, String playerRank,
                              int anteBet, int playBet, int pairPlusBet,
                              int anteResult, int playResult, int pairPlusResult,
                              int roundTotal, int totalWinnings) {

    public boolean folded() {
        return "FOLDED".equals(outcome);
    }

    // RESULT: outcome <-> dealerCards -> dealerRank -> dealerQualifies <-> playerRank <-> ante <-> play <-> pairPlus <-> anteRes
    // -> playRes -> ppRes -> round -> total
    // (the dealer cards, argument 1, are read separately by the model)
    public static RoundResultView fromMessage(Message m) throws ProtocolException {
        if (m.argCount() != 13) {
            throw new ProtocolException("RESULT needs 13 arguments but had " + m.argCount());
        }
        return new RoundResultView(m.arg(0), m.arg(2), Boolean.parseBoolean(m.arg(3)), m.arg(4),
                m.intArg(5), m.intArg(6), m.intArg(7), m.intArg(8), m.intArg(9), m.intArg(10),
                m.intArg(11), m.intArg(12));
    }
}
