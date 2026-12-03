package mini.projet_dac;

import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The rules that keep cars from the two roads apart in the middle of the crossroad.
 *
 * <p>Only the road with a green light may enter. Changing the lights turns both red, waits
 * until the last car has left the intersection, and only then gives the other road green.
 * Every check and every update of the shared state happens while holding one lock, so:
 *
 * <ul>
 *   <li>a car checks for green and counts itself into the intersection in the same critical
 *       section. When these were two separate steps, the lights could change in between
 *       and a car from each road could be in the middle at once (a check-then-act race);</li>
 *   <li>every wait is in a {@code while} loop that re-checks its condition after waking, so a
 *       spurious wake-up or a signal meant for an earlier state cannot let a thread through.</li>
 * </ul>
 *
 * There is no Swing code here, so the rules can be stress-tested without a screen.
 */
public final class IntersectionGate {

    /** The two crossing roads. */
    public enum Road {
        ROAD_1, ROAD_2;

        Road other() {
            return this == ROAD_1 ? ROAD_2 : ROAD_1;
        }
    }

    private final ReentrantLock lock;
    private final Condition road1Green;
    private final Condition road2Green;
    private final Condition intersectionCleared;

    /** The road that has green, or null while the lights are changing (both red). */
    private Road greenRoad = Road.ROAD_1;
    /** The road that had green before the current change, so we know which road comes next. */
    private Road lastGreenRoad = Road.ROAD_1;
    private int carsInside;

    public IntersectionGate() {
        this(new ReentrantLock());
    }

    /**
     * Uses {@code lock} for its own state, so callers that hold the same lock (the Swing
     * light manager does, to update the lights and timer) can call in without a second lock.
     */
    public IntersectionGate(ReentrantLock lock) {
        this.lock = lock;
        this.road1Green = lock.newCondition();
        this.road2Green = lock.newCondition();
        this.intersectionCleared = lock.newCondition();
    }

    /** Blocks until {@code road} has green, then counts one car into the intersection. */
    public void enter(Road road) throws InterruptedException {
        lock.lock();
        try {
            while (greenRoad != road) {
                greenCondition(road).await();
            }
            carsInside++;
        } finally {
            lock.unlock();
        }
    }

    /** Counts one car out of the intersection, waking the light change if it was the last one. */
    public void exit() {
        lock.lock();
        try {
            if (carsInside == 0) {
                throw new IllegalStateException("exit() without a matching enter()");
            }
            carsInside--;
            if (carsInside == 0) {
                intersectionCleared.signalAll();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Changes the lights: the green road turns red at once, then this waits until the
     * intersection is empty before the other road turns green.
     *
     * @return the road that now has green
     */
    public Road switchLights() throws InterruptedException {
        lock.lock();
        try {
            Road next = lastGreenRoad.other();
            greenRoad = null;
            while (carsInside != 0) {
                intersectionCleared.await();
            }
            greenRoad = next;
            lastGreenRoad = next;
            greenCondition(next).signalAll();
            return next;
        } finally {
            lock.unlock();
        }
    }

    /** The road with green, or null while the lights are changing. */
    public Road greenRoad() {
        lock.lock();
        try {
            return greenRoad;
        } finally {
            lock.unlock();
        }
    }

    /** Number of cars in the middle of the crossroad right now. */
    public int carsInside() {
        lock.lock();
        try {
            return carsInside;
        } finally {
            lock.unlock();
        }
    }

    private Condition greenCondition(Road road) {
        return road == Road.ROAD_1 ? road1Green : road2Green;
    }
}
