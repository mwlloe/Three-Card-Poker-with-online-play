package poker.ui;

// formats dollar amounts for the screens. signs are written out (+/-) so wins and losses never fully rely on color
public final class Money {
    private Money() { }

    // 40 -> "+$40", -5 -> "-$5", 0 -> "$0"
    public static String signed(int amount) {
        if (amount > 0) return "+$" + amount;
        if (amount < 0) return "-$" + Math.abs(amount);
        return "$0";
    }

    // 25 -> "$25"
    public static String plain(int amount) {
        return "$" + amount;
    }
}
