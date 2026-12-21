package poker.ui;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import poker.client.model.CardView;

import java.util.List;

// builds the little card nodes shown on the Game and Results screens (styled by the "card" CSS classes)
// slight change the client no longer has the Card class, so every method that took a Card now takes
// a CardView, which only holds text to draw
public final class CardViews {
    private CardViews() { }

    // a face-up card ie "Q" over ♥
    public static Label faceUp(CardView card) {
        Label label = new Label();
        label.getStyleClass().add("card");
        turnFaceUp(label, card);
        return label;
    }

    // A face-down card
    public static Label faceDown() {
        Label label = new Label("?");
        label.getStyleClass().addAll("card", "card-back");
        label.setAccessibleText("Face-down card");
        return label;
    }

    // another slight tweak; an empty dashed slot, shown before any cards have been dealt
    public static Label emptySlot() {
        Label label = new Label("-");
        label.getStyleClass().addAll("card", "card-empty");
        label.setAccessibleText("Empty card slot");
        return label;
    }

    // turns an existing card node face up via flip animation
    public static void turnFaceUp(Label label, CardView card) {
        label.getStyleClass().removeAll("card-back", "card-empty", "card-face", "card-red");
        label.getStyleClass().add("card-face");
        if (card.isRed()) {
            label.getStyleClass().add("card-red");
        }
        label.setText(card.rank() + "\n" + card.suitSymbol());
        label.setAccessibleText(card.describe());
    }

    // replaces everything in the box with the hand, face up or face down
    public static void fill(HBox box, List<CardView> hand, boolean faceUp) {
        box.getChildren().clear();
        for (CardView card : hand) {
            box.getChildren().add(faceUp ? faceUp(card) : faceDown());
        }
    }

    // another change: dealers cards stay hidden until result arrives, so the client only knows how many there are
    public static void fillFaceDown(HBox box, int count) {
        box.getChildren().clear();
        for (int i = 0; i < count; i++) {
            box.getChildren().add(faceDown());
        }
    }

    // count empty slots
    public static void fillEmpty(HBox box, int count) {
        box.getChildren().clear();
        for (int i = 0; i < count; i++) {
            box.getChildren().add(emptySlot());
        }
    }

    // dims every card in the box. used for a folded hand
    public static void dim(HBox box) {
        for (Node node : box.getChildren()) {
            node.getStyleClass().add("card-folded");
        }
    }
}
