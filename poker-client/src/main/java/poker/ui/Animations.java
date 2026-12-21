package poker.ui;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.Transition;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.util.Duration;

import java.util.function.IntFunction;

/**
 * THE animation factory ;). each method RETURNS an animation; the controller decides when to play() it
 * and skips it when "Reduce motion" is on. every animation explains a game event:
 *
 *   A1 dealCard   cards slide from the deck to the hands      -> shows where the cards came from
 *   A2 flipCard   dealer cards flip over one by one           -> builds the reveal, shows the dealer hand was fixed
 *   A3 pulse      winning hand pulses; countTo counts payouts -> draws the eye to what just changed
 *   A4 fade       screens fade in                             -> shows that the screen changed
 */
public final class Animations {

    private Animations() { }

    // A4: fade a node. ie fade(root, 0, 1, 250)
    public static FadeTransition fade(Node node, double from, double to, double millis) {
        FadeTransition fade = new FadeTransition(Duration.millis(millis), node);
        fade.setFromValue(from);
        fade.setToValue(to);
        return fade;
    }

    /**
     * A1: the card starts (fromX, fromY) away from its final spot, usually the deck, and slides in
     * the offset is applied immediately, so the card never flashes at its final position first
     */
    public static Animation dealCard(Node card, double fromX, double fromY, double delayMillis) {
        card.setTranslateX(fromX);
        card.setTranslateY(fromY);
        TranslateTransition move = new TranslateTransition(Duration.millis(380), card);
        move.setToX(0);
        move.setToY(0);
        move.setInterpolator(Interpolator.EASE_OUT);
        return new SequentialTransition(new PauseTransition(Duration.millis(delayMillis)), move);
    }

    // A2: squeeze the card flat, swap its face while it is edge-on, then open it again
    public static Animation flipCard(Node card, Runnable swapFace) {
        ScaleTransition close = new ScaleTransition(Duration.millis(160), card);
        close.setToX(0.02);
        close.setOnFinished(e -> swapFace.run());
        ScaleTransition open = new ScaleTransition(Duration.millis(160), card);
        open.setFromX(0.02);
        open.setToX(1.0);
        return new SequentialTransition(close, open);
    }

    // A3: grow to 115% and back
    public static Animation pulse(Node node) {
        ScaleTransition pulse = new ScaleTransition(Duration.millis(260), node);
        pulse.setToX(1.15);
        pulse.setToY(1.15);
        pulse.setCycleCount(2);
        pulse.setAutoReverse(true);
        return pulse;
    }

    // A3: count a labels number from one value to another. the label always ends on the exact final text
    public static Animation countTo(Label label, int from, int to, IntFunction<String> format, double millis) {
        Transition count = new Transition() {
            { setCycleDuration(Duration.millis(millis)); }

            @Override
            protected void interpolate(double fraction) {
                label.setText(format.apply(from + (int) Math.round((to - from) * fraction)));
            }
        };
        count.setOnFinished(e -> label.setText(format.apply(to)));
        return count;
    }
}
