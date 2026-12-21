package poker.server.game;

import poker.model.Player;
import poker.protocol.Protocol;
import poker.server.registry.ClientInfo;
import poker.service.GameService;

/**
a single connected players private game

it wraps the GameService from project 2 (one service per player, started in one-player mode), so every
client plays on its own deck, its own dealer hand and its own winnings. nothing in here is static or shared
 */
public class PlayerSession {
    private final ClientInfo info;
    private final GameService game = new GameService();

    public PlayerSession(ClientInfo info) {
        this.info = info;
        game.startGame(1);
    }

    public ClientInfo getInfo() { return info; }
    public GameService getGame() { return game; }
    public Player getPlayer() { return game.getPlayer(0); }

    // the GamePhase from project 2 translated into the names used on the wire
    public String phaseName() {
        return switch (game.getPhase()) {
            case BETTING -> Protocol.PHASE_AWAITING_BET;
            case DECIDING -> Protocol.PHASE_AWAITING_DECISION;
            case RESOLVED -> Protocol.PHASE_ROUND_OVER;
        };
    }
}
