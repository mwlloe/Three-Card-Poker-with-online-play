package poker.ui;

import java.util.Objects;

// two visual themes, both use the same style-class names; only the colors differ
public enum Theme {
    CASINO("Casino", "/poker/css/casino.css"),
    LIGHT("Light (high contrast)", "/poker/css/light.css");

    private final String label;
    private final String resource;

    Theme(String label, String resource) {
        this.label = label;
        this.resource = resource;
    }

    public String getStylesheetUrl() {
        return Objects.requireNonNull(Theme.class.getResource(resource), "Missing stylesheet " + resource)
                .toExternalForm();
    }

    // ComboBox shows this text
    @Override public String toString() { return label; }
}
