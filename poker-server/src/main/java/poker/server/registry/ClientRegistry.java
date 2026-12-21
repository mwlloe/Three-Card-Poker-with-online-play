package poker.server.registry;

import poker.protocol.Protocol;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
THE shared mutable collection of connected clients

who interacts with it?:   every ClientHandler thread, the JavaFX thread, and tests

the map is private and every access goes through a ReentrantReadWriteLock
  - write lock : register(), remove()
  - read lock  : find(), size(), isNameTaken(), snapshot()

register() checks "is the name free?" and then inserts, inside one write lock. with a plain ConcurrentHashMap those would be
two separate steps and two clients named "alex" could both pass the check

the live map never leaves this class. snapshot() hands out an unmodifiable copy, so the window can loop overit freely without
holding a lock and without a ConcurrentModificationException

no socket I/O and no listener callbacks ever happen while a lock is held, and there is only one lock
 */
public class ClientRegistry {
    private final Map<Integer, ClientInfo> clients = new LinkedHashMap<>();    // guarded by lock
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final AtomicInteger nextId = new AtomicInteger(Protocol.FIRST_CLIENT_ID);

    /**
     * adds a new client and gives it the next id (101, 102, ...). ids are never reused during one run
     * @return the new ClientInfo, or empty when another client already uses that name (case-insensitive)
     */
    public Optional<ClientInfo> register(String name, String remoteAddress) {
        lock.writeLock().lock();
        try {
            if (nameTakenLocked(name)) {
                return Optional.empty();
            }
            ClientInfo info = new ClientInfo(nextId.getAndIncrement(), name, remoteAddress);
            clients.put(info.getId(), info);
            return Optional.of(info);
        } finally {
            lock.writeLock().unlock();
        }
    }

    // removes a client. returns empty when it was already gone; can remove more than once without issue
    public Optional<ClientInfo> remove(int id) {
        lock.writeLock().lock();
        try {
            return Optional.ofNullable(clients.remove(id));
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Optional<ClientInfo> find(int id) {
        lock.readLock().lock();
        try {
            return Optional.ofNullable(clients.get(id));
        } finally {
            lock.readLock().unlock();
        }
    }

    public int size() {
        lock.readLock().lock();
        try {
            return clients.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    public boolean isNameTaken(String name) {
        lock.readLock().lock();
        try {
            return nameTakenLocked(name);
        } finally {
            lock.readLock().unlock();
        }
    }

    // a safe copy to iterate over. later changes to the registry do not affect the returned list
    public List<ClientInfo> snapshot() {
        lock.readLock().lock();
        try {
            return List.copyOf(new ArrayList<>(clients.values()));
        } finally {
            lock.readLock().unlock();
        }
    }

    // caller must already hold the lock
    private boolean nameTakenLocked(String name) {
        for (ClientInfo info : clients.values()) {
            if (info.getName().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }
}
