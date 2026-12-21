package poker.server.registry;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

/**
~ what the server knows about one connected client

thread safety: id, name, address and time never change after construction. the three changing fields are
written by that clients own handler thread but read by the JavaFX thread
 */
public class ClientInfo {
    private final int id;
    private final String name;
    private final String remoteAddress;
    private final Instant connectedAt = Instant.now();

    private volatile String status = "BETTING";
    private volatile int winnings;
    private final AtomicInteger roundsPlayed = new AtomicInteger();

    public ClientInfo(int id, String name, String remoteAddress) {
        this.id = id;
        this.name = name;
        this.remoteAddress = remoteAddress;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public String getRemoteAddress() { return remoteAddress; }
    public Instant getConnectedAt() { return connectedAt; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public int getWinnings() { return winnings; }
    public void setWinnings(int winnings) { this.winnings = winnings; }

    public int getRoundsPlayed() { return roundsPlayed.get(); }
    public int incrementRounds() { return roundsPlayed.incrementAndGet(); }

    // one line of text for the ListView, ie "[101] alex   127.0.0.1:50122   BETTING   rounds=2  total=+$15"
    @Override
    public String toString() {
        String total = winnings >= 0 ? "+$" + winnings : "-$" + Math.abs(winnings);
        return String.format("[%d] %-10s %-18s %-10s rounds=%d  total=%s",
                id, name, remoteAddress, status, roundsPlayed.get(), total);
    }
}
