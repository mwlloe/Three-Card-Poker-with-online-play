package poker.service;

// the stages of one round. the screens read this to decide what to enable and what to 'say'
public enum GamePhase {
    // players choose Ante & optional Pair Plus, then Deal
    BETTING,
    
    // cards are dealt; each player chooses Play or Fold
    DECIDING,
    
    // dealer hand revealed, payouts calculated
    RESOLVED
}
