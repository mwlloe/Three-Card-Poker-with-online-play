package poker.server;

import org.junit.jupiter.api.Test;
import poker.model.Card;
import poker.protocol.Message;
import poker.protocol.Protocol;
import poker.server.game.GameCoordinator;
import poker.server.game.PlayerSession;
import poker.server.registry.ClientInfo;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// the server is authoritative, so the rules of who may do what and when are tested here without any network
class GameCoordinatorTest {
    private final GameCoordinator coordinator = new GameCoordinator(new ServerEventListener() { });

    private PlayerSession newSession(int id, String name) {
        return new PlayerSession(new ClientInfo(id, name, "test"));
    }

    private List<Message> send(PlayerSession s, String wire) throws Exception {
        return coordinator.handle(s, Message.parse(wire));
    }

    @Test
    void betDealsThreeCardsAndMovesToDecision() throws Exception {
        PlayerSession s = newSession(101, "alex");
        List<Message> replies = send(s, "BET|10|5");
        assertEquals(2, replies.size());
        assertEquals(Protocol.CARDS, replies.get(0).type());
        assertEquals(3, replies.get(0).arg(0).split(",").length);
        assertEquals(Protocol.STATE, replies.get(1).type());
        assertEquals(Protocol.PHASE_AWAITING_DECISION, replies.get(1).arg(0));
    }

    @Test
    void cardsReplyNeverContainsTheDealersHand() throws Exception {
        PlayerSession s = newSession(101, "alex");
        List<Message> replies = send(s, "BET|5|0");
        List<String> playerCards = List.of(replies.get(0).arg(0).split(","));
        for (Card dealerCard : s.getGame().getDealer().getHand()) {
            assertFalse(playerCards.contains(dealerCard.rankSymbol() + dealerCard.getSuit()));
        }
    }

    @Test
    void betIsRejectedOutsideTheBettingPhase() throws Exception {
        PlayerSession s = newSession(101, "alex");
        send(s, "BET|10|5");
        List<Message> replies = send(s, "BET|10|5");
        assertEquals(Protocol.ERROR, replies.get(0).type());
        assertEquals(Protocol.ERR_BAD_PHASE, replies.get(0).arg(0));
        assertEquals(Protocol.PHASE_AWAITING_DECISION, replies.get(1).arg(0)); // state is re-sent, unchanged
    }

    @Test
    void invalidWagersAreRejectedAndNothingChanges() throws Exception {
        PlayerSession s = newSession(101, "alex");
        for (String bad : new String[]{"BET|7|0", "BET|30|0", "BET|0|0", "BET|5|7", "BET|5|30", "BET|x|y"}) {
            List<Message> replies = send(s, bad);
            assertEquals(Protocol.ERR_BAD_WAGER, replies.get(0).arg(0), bad);
            assertEquals(Protocol.PHASE_AWAITING_BET, s.phaseName());
        }
        assertEquals(Protocol.ERR_MALFORMED, send(s, "BET|5").get(0).arg(0));
    }

    @Test
    void playResolvesTheRoundAndSendsAFullResult() throws Exception {
        PlayerSession s = newSession(101, "alex");
        send(s, "BET|10|5");
        List<Message> replies = send(s, "PLAY");
        Message result = replies.get(0);
        assertEquals(Protocol.RESULT, result.type());
        assertEquals(13, result.argCount());
        assertEquals(3, result.arg(1).split(",").length);     // the dealers cards are revealed now
        assertEquals("10", result.arg(5));               // ante bet
        assertEquals("10", result.arg(6));               // play bet equals the ante
        assertEquals(String.valueOf(s.getPlayer().getTotalWinnings()), result.arg(12));
        assertEquals(Protocol.PHASE_ROUND_OVER, s.phaseName());
        assertEquals(1, s.getInfo().getRoundsPlayed());
    }

    @Test
    void foldLosesAnteAndPairPlusAndPlacesNoPlayBet() throws Exception {
        PlayerSession s = newSession(101, "alex");
        send(s, "BET|10|5");
        Message result = send(s, "FOLD").get(0);
        assertEquals("FOLDED", result.arg(0));
        assertEquals("-10", result.arg(8));
        assertEquals("0", result.arg(9));
        assertEquals("-5", result.arg(10));
        assertEquals("-15", result.arg(11));
        assertEquals("-15", result.arg(12));
    }

    @Test
    void decisionBeforeBetIsRejected() throws Exception {
        PlayerSession s = newSession(101, "alex");
        assertEquals(Protocol.ERR_BAD_PHASE, send(s, "PLAY").get(0).arg(0));
        assertEquals(Protocol.ERR_BAD_PHASE, send(s, "FOLD").get(0).arg(0));
        assertEquals(Protocol.ERR_BAD_PHASE, send(s, "NEW_ROUND").get(0).arg(0));
    }

    @Test
    void newRoundOnlyAfterTheRoundIsOverAndKeepsWinnings() throws Exception {
        PlayerSession s = newSession(101, "alex");
        send(s, "BET|10|0");
        send(s, "FOLD");
        List<Message> replies = send(s, "NEW_ROUND");
        assertEquals(Protocol.STATE, replies.get(0).type());
        assertEquals(Protocol.PHASE_AWAITING_BET, replies.get(0).arg(0));
        assertEquals("-10", replies.get(0).arg(1));        // cumulative winnings are kept
        assertEquals("0", replies.get(0).arg(2));         // wagers are cleared
    }

    @Test
    void unknownCommandIsRejected() throws Exception {
        PlayerSession s = newSession(101, "alex");
        assertEquals(Protocol.ERR_UNKNOWN_COMMAND, send(s, "DANCE").get(0).arg(0));
    }

    @Test
    void twoPlayersNeverShareState() throws Exception {
        PlayerSession alex = newSession(101, "alex");
        PlayerSession bea = newSession(102, "bea");
        send(alex, "BET|25|25");
        assertEquals(Protocol.PHASE_AWAITING_DECISION, alex.phaseName());
        assertEquals(Protocol.PHASE_AWAITING_BET, bea.phaseName());
        send(alex, "FOLD");
        assertEquals(0, bea.getPlayer().getTotalWinnings());
        assertTrue(alex.getPlayer().getTotalWinnings() < 0);
        assertTrue(bea.getGame().getDealer().getHand().isEmpty());  // beas dealer has not dealt anything
    }
}
