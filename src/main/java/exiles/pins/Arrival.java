package exiles.pins;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Notices once when the player comes to a waypoint. One that was set right here counts after the player has left and come back. */
final class Arrival {
    /** In blocks. The height keeps a waypoint far below from being cleared by walking over it. */
    static final int NEAR = 8, HEIGHT = 20;
    private final Set<Object> away = Collections.newSetFromMap(new IdentityHashMap<>());

    /** Takes the way from the player to the waypoint. */
    boolean reached(Object pin, double dx, double dy, double dz) {
        if (Math.hypot(dx, dz) <= NEAR && Math.abs(dy) <= HEIGHT) return away.remove(pin);
        away.add(pin);
        return false;
    }
    /** Forgets the waypoints that are gone. */
    void keep(Collection<?> pins) { away.retainAll(pins); }
}
