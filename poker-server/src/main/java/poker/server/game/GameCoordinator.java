package poker.server.game;

import poker.logic.ThreeCardLogic;
import poker.model.Card;
import poker.model.Player;
import poker.protocol.Message;
import poker.protocol.Protocol;
import poker.protocol.ProtocolException;
import poker.server.ServerEventListener;
import poker.service.GamePhase;
import poker.service.GameService;
import poker.service.RoundResult;
import poker.service.RoundResult.PlayerResult;

import java.util.ArrayList;
import java.util.List;

/**
turns one request from a client into the list of replies for that client
it is the only place that decides what is allowed in which phase, so the server stays authoritative

thread safety: this class has NO mutable fields. everything that changes lives in the PlayerSession that is passed in, and a session belongs
to one handler thread. so many handler threads can call handle() at the same moment on different sessions and they cannot interfere
 */
public class GameCoordinator {
    private final ServerEventListener listener;

    public GameCoordinator(ServerEventListener listener) {
        this.listener = listener;
    }

    // never returns null. on any rejection the reply is error followed by the current state
    public List<Message> handle(PlayerSession session, Message request) {
        return switch (request.type()) {
            case Protocol.BET -> onBet(session, request);
            case Protocol.PLAY -> onDecision(session, request, true);
            case Protocol.FOLD -> onDecision(session, request, false);
            case Protocol.NEW_ROUND -> onNewRound(session, request);
            default -> reject(session, Protocol.ERR_UNKNOWN_COMMAND, "unknown command " + request.type());
        };
    }

    // ------------------------------------------------------------------ requests
    private List<Message> onBet(PlayerSession s, Message m) {
        if (m.argCount() != 2) {
            return reject(s, Protocol.ERR_MALFORMED, "BET needs two arguments: BET|ante|pairPlus");
        }
        GameService game = s.getGame();
        if (game.getPhase() != GamePhase.BETTING) {
            return reject(s, Protocol.ERR_BAD_PHASE, "BET is not allowed in phase " + s.phaseName());
        }
        int ante;
        int pairPlus;
        try {
            ante = m.intArg(0);
            pairPlus = m.intArg(1);
        } catch (ProtocolException e) {
            return reject(s, Protocol.ERR_BAD_WAGER, "wagers must be whole numbers");
        }
        // the rules for a valid wager come from GameService (project 2), not from the client
        if (!GameService.isValidAnte(ante)) {
            return reject(s, Protocol.ERR_BAD_WAGER, "ante must be $" + GameService.MIN_WAGER + "-$"
                    + GameService.MAX_WAGER + " in $" + GameService.WAGER_STEP + " steps");
        }
        if (!GameService.isValidPairPlus(pairPlus)) {
            return reject(s, Protocol.ERR_BAD_WAGER, "pair plus must be $0 or $" + GameService.MIN_WAGER + "-$"
                    + GameService.MAX_WAGER + " in $" + GameService.WAGER_STEP + " steps");
        }
        game.placeWagers(0, ante, pairPlus);
        game.deal();

        s.getInfo().setStatus("DECIDING");
        listener.onClientUpdated(s.getInfo());
        listener.onGameEvent(who(s) + " dealt a hand (ante $" + ante + ", pair plus $" + pairPlus + ")");

        List<Message> replies = new ArrayList<>();
        replies.add(Message.of(Protocol.CARDS, cardsCsv(s.getPlayer().getHand())));      // ONLY this player's cards
        replies.add(stateMessage(s));
        return replies;
    }

    private List<Message> onDecision(PlayerSession s, Message m, boolean play) {
        String verb = play ? Protocol.PLAY : Protocol.FOLD;
        if (m.argCount() != 0) {
            return reject(s, Protocol.ERR_MALFORMED, verb + " takes no arguments");
        }
        GameService game = s.getGame();
        if (!game.canDecide(0)) {
            return reject(s, Protocol.ERR_BAD_PHASE, verb + " is not allowed in phase " + s.phaseName());
        }
        if (play) {
            game.play(0);
        } else {
            game.fold(0);
        }
        // a single player is always "everyone decided", so the round resolves right away
        RoundResult result = game.resolveRound();
        PlayerResult pr = result.players().get(0);

        s.getInfo().incrementRounds();
        s.getInfo().setWinnings(pr.totalWinnings());
        s.getInfo().setStatus("ROUND_OVER");
        listener.onClientUpdated(s.getInfo());
        listener.onGameEvent(who(s) + " chose " + verb + ": " + pr.outcome() + ", round "
                + signed(pr.roundTotal()) + ", total " + signed(pr.totalWinnings()));

        List<Message> replies = new ArrayList<>();
        replies.add(resultMessage(game, result, pr));
        return replies;
    }

    private List<Message> onNewRound(PlayerSession s, Message m) {
        if (m.argCount() != 0) {
            return reject(s, Protocol.ERR_MALFORMED, "NEW_ROUND takes no arguments");
        }
        GameService game = s.getGame();
        if (game.getPhase() != GamePhase.RESOLVED) {
            return reject(s, Protocol.ERR_BAD_PHASE, "NEW_ROUND is not allowed in phase " + s.phaseName());
        }
        game.startNextRound();
        s.getInfo().setStatus("BETTING");
        listener.onClientUpdated(s.getInfo());
        listener.onGameEvent(who(s) + " started a new round");
        List<Message> replies = new ArrayList<>();
        replies.add(stateMessage(s));
        return replies;
    }

    // ------------------------------------------------------------------ building replies
    // STATE -> phase -> totalWinnings -> ante -> pairPlus
    public Message stateMessage(PlayerSession s) {
        Player p = s.getPlayer();
        return Message.of(Protocol.STATE, s.phaseName(), p.getTotalWinnings(), p.getAnteBet(), p.getPairPlusBet());
    }

    // RESULT -> outcome -> dealerCards -> dealerRank -> dealerQualifies -> playerRank -> ante -> play -> pairPlus -> anteRes
    //  -> playRes -> ppRes -> roundTotal -> total
    private Message resultMessage(GameService game, RoundResult result, PlayerResult pr) {
        return Message.of(Protocol.RESULT,
                pr.outcome().name(),
                cardsCsv(game.getDealer().getHand()),
                ThreeCardLogic.handName(result.dealerRank()),
                result.dealerQualifies(),
                ThreeCardLogic.handName(pr.handRank()),
                pr.anteBet(), pr.playBet(), pr.pairPlusBet(),
                pr.anteResult(), pr.playResult(), pr.pairPlusResult(),
                pr.roundTotal(), pr.totalWinnings());
    }

    // "QS,10H,7C": rank symbol + suit letter, the same text the Card class already knows how to make
    static String cardsCsv(List<Card> hand) {
        StringBuilder sb = new StringBuilder();
        for (Card card : hand) {
            if (sb.length() > 0) {
                sb.append(Protocol.CARD_SEPARATOR);
            }
            sb.append(card.rankSymbol()).append(card.getSuit());
        }
        return sb.toString();
    }

    // a rejected request changes nothing: "ERROR", then the unchanged state so the client can re-sync its screen
    private List<Message> reject(PlayerSession s, String code, String text) {
        listener.onError(who(s) + " request rejected: " + code + " - " + text);
        List<Message> replies = new ArrayList<>();
        replies.add(Message.error(code, text));
        replies.add(stateMessage(s));
        return replies;
    }

    private static String who(PlayerSession s) {
        return "client " + s.getInfo().getId() + " (" + s.getInfo().getName() + ")";
    }

    private static String signed(int amount) {
        return amount >= 0 ? "+$" + amount : "-$" + Math.abs(amount);
    }
}
