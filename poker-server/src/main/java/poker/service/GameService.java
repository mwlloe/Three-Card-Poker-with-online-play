package poker.service;

import poker.logic.ThreeCardLogic;
import poker.model.Card;
import poker.model.Dealer;
import poker.model.Player;
import poker.service.RoundResult.Outcome;
import poker.service.RoundResult.PlayerResult;

import java.util.ArrayList;
import java.util.List;

/**
 * coordinates a game: wagers, dealing, Play/Fold decisions, dealer reveal, results, next round
 * controllers call this class; this class calls the model and ThreeCardLogic
 *
 * round flow:  BETTING --> placeWagers, deal --> DECIDING --> play/fold --> (all decided) --> resolveRound --> RESOLVED
 */
public class GameService {
    public static final int MIN_WAGER = 5;
    public static final int MAX_WAGER = 25;
    // wagers go up in $5 steps
    public static final int WAGER_STEP = 5;

    /**
     * what happens to the ANTE when the dealer does not qualify (the Play wager is always returned)
     * >> ante is carried forward >>
     * RETURNED is the default: the Ante is neither won nor lost */
    public enum NoQualifyAnte { RETURNED, PAYS_EVEN_MONEY }

    private final Dealer dealer = new Dealer();
    private final List<Player> players = new ArrayList<>();
    private final NoQualifyAnte noQualifyAnte;
    private GamePhase phase = GamePhase.BETTING;
    private RoundResult lastResult;

    public GameService() {
        this(NoQualifyAnte.RETURNED);
    }

    public GameService(NoQualifyAnte noQualifyAnte) {
        this.noQualifyAnte = noQualifyAnte;
    }

    // ------------------------------------------------------------------ setup
    public void startGame(int playerCount) {
        if (playerCount < 1 || playerCount > 2) {
            throw new IllegalArgumentException("1 or 2 players, but was " + playerCount);
        }
        players.clear();
        for (int i = 0; i < playerCount; i++) {
            players.add(new Player());
        }
        phase = GamePhase.BETTING;
        lastResult = null;
        dealer.startNewRound();
    }

    public void startNextRound() {
        for (Player p : players) {
            p.resetForNextRound();     // keeps cumulative winnings
        }
        lastResult = null;
        phase = GamePhase.BETTING;
        dealer.startNewRound();
    }

    // ------------------------------------------------------------------ simple getters
    public GamePhase getPhase() { return phase; }
    public int getPlayerCount() { return players.size(); }
    public Player getPlayer(int index) { return players.get(index); }   // 0-based
    public Dealer getDealer() { return dealer; }
    public RoundResult getLastResult() { return lastResult; }
    public NoQualifyAnte getNoQualifyAnte() { return noQualifyAnte; }

    // ------------------------------------------------------------------ wager validation
    // Ante must be $5-$25, in $5 steps
    public static boolean isValidAnte(int amount) {
        return amount >= MIN_WAGER && amount <= MAX_WAGER && amount % WAGER_STEP == 0;
    }

    // Pair Plus is optional, user enters $0 (none) or a valid Ante-sized amount
    public static boolean isValidPairPlus(int amount) {
        return amount == 0 || isValidAnte(amount);
    }

    // ------------------------------------------------------------------ the round
    // stores a players wagers. only allowed while betting!
    public void placeWagers(int playerIndex, int ante, int pairPlus) {
        if (phase != GamePhase.BETTING) {
            throw new IllegalStateException("Wagers can only be changed while betting");
        }
        if (!isValidAnte(ante)) {
            throw new IllegalArgumentException("Ante must be $" + MIN_WAGER + "-$" + MAX_WAGER
                    + " in $" + WAGER_STEP + " steps, but was $" + ante);
        }
        if (!isValidPairPlus(pairPlus)) {
            throw new IllegalArgumentException("Pair Plus must be $0 or $" + MIN_WAGER + "-$" + MAX_WAGER
                    + " in $" + WAGER_STEP + " steps, but was $" + pairPlus);
        }
        Player p = players.get(playerIndex);
        p.setAnteBet(ante);
        p.setPairPlusBet(pairPlus);
    }

    // true only while betting and when EVERY player has a valid Ante
    public boolean canDeal() {
        if (phase != GamePhase.BETTING || players.isEmpty()) {
            return false;
        }
        for (Player p : players) {
            if (!isValidAnte(p.getAnteBet()) || !isValidPairPlus(p.getPairPlusBet())) {
                return false;
            }
        }
        return true;
    }

    // new shuffled deck, 3 cards to every player and to the dealer, then DECIDING
    public void deal() {
        if (!canDeal()) {
            throw new IllegalStateException("Cannot deal yet: every player needs a valid Ante");
        }
        dealer.startNewRound();
        for (Player p : players) {
            p.setHand(dealer.dealHand());
        }
        dealer.setHand(dealer.dealHand());
        phase = GamePhase.DECIDING;
    }

    // true only while deciding, and only for a player who has not chosen yet
    public boolean canDecide(int playerIndex) {
        return phase == GamePhase.DECIDING && players.get(playerIndex).getDecision() == Player.Decision.NONE;
    }

    // places the Play wager which is equal to the Ante
    public void play(int playerIndex) {
        requireCanDecide(playerIndex);
        Player p = players.get(playerIndex);
        p.setPlayBet(p.getAnteBet());
        p.setDecision(Player.Decision.PLAY);
    }

    // Folds: Ante and Pair Plus are forfeited when the round is over
    public void fold(int playerIndex) {
        requireCanDecide(playerIndex);
        Player p = players.get(playerIndex);
        p.setPlayBet(0);
        p.setDecision(Player.Decision.FOLD);
    }

    public boolean allPlayersDecided() {
        if (phase != GamePhase.DECIDING || players.isEmpty()) {
            return false;
        }
        for (Player p : players) {
            if (p.getDecision() == Player.Decision.NONE) {
                return false;
            }
        }
        return true;
    }

    /**
     * works out every payout, updates cumulative winnings, moves to RESOLVED and returns the result.
     * Rules:
     *   fold                    -> lose Ante and Pair Plus (no Play wager was placed)
     *   Pair Plus (not folded)  -> judged on the players hand alone, dealer ignored
     *   dealer does not qualify -> play wager returned; Ante per NoQualifyAnte
     *   dealer qualifies        -> better hand wins Ante and Play at even money, worse loses both, tie returns both
     */
    public RoundResult resolveRound() {
        if (!allPlayersDecided()) {
            throw new IllegalStateException("Every player must choose Play or Fold first");
        }
        ArrayList<Card> dealerHand = dealer.getHand();
        boolean qualifies = ThreeCardLogic.dealerQualifies(dealerHand);
        int dealerRank = ThreeCardLogic.evalHand(dealerHand);

        List<PlayerResult> results = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            int ante = p.getAnteBet();
            int play = p.getPlayBet();
            int pairPlus = p.getPairPlusBet();
            int handRank = ThreeCardLogic.evalHand(p.getHand());

            Outcome outcome;
            int anteResult;
            int playResult;
            int pairPlusResult;

            if (p.getDecision() == Player.Decision.FOLD) {
                outcome = Outcome.FOLDED;
                anteResult = -ante;
                playResult = 0;
                pairPlusResult = -pairPlus;
            } else {
                int pairPlusWon = ThreeCardLogic.evalPPWinnings(p.getHand(), pairPlus);
                pairPlusResult = pairPlus == 0 ? 0 : (pairPlusWon > 0 ? pairPlusWon : -pairPlus);

                if (!qualifies) {
                    outcome = Outcome.DEALER_DID_NOT_QUALIFY;
                    playResult = 0;
                    anteResult = noQualifyAnte == NoQualifyAnte.PAYS_EVEN_MONEY ? ante : 0;
                } else {
                    int winner = ThreeCardLogic.compareHands(dealerHand, p.getHand());
                    if (winner == ThreeCardLogic.PLAYER_WINS) {
                        outcome = Outcome.WIN;
                        anteResult = ante;
                        playResult = play;
                    } else if (winner == ThreeCardLogic.DEALER_WINS) {
                        outcome = Outcome.LOSS;
                        anteResult = -ante;
                        playResult = -play;
                    } else {
                        outcome = Outcome.PUSH;
                        anteResult = 0;
                        playResult = 0;
                    }
                }
            }

            p.addWinnings(anteResult + playResult + pairPlusResult);
            results.add(new PlayerResult(i + 1, outcome, handRank, ante, play, pairPlus,
                    anteResult, playResult, pairPlusResult, p.getTotalWinnings()));
        }

        phase = GamePhase.RESOLVED;
        lastResult = new RoundResult(qualifies, dealerRank, results);
        return lastResult;
    }

    private void requireCanDecide(int playerIndex) {
        if (!canDecide(playerIndex)) {
            throw new IllegalStateException("Player " + (playerIndex + 1) + " cannot choose Play or Fold right now");
        }
    }
}
