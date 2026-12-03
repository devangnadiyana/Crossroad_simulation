package mini.projet_dac;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The queue of cars waiting in one lane.
 *
 * <p>In the original simulation each car worked out on its own where to stop, so cars stopped
 * short of the line, overlapped, or drove into each other. Here the lane hands every car a
 * {@link Permission} that says exactly where to stop: the first car at the stop line, the
 * second {@value #CAR_GAP} pixels behind it, and so on. When the front car drives off, every
 * car behind it moves up one place.
 *
 * <p>Thread safety:
 * <ul>
 *   <li>one fair {@link ReentrantLock} guards the queue, so cars enter in the order they asked;</li>
 *   <li>a car arriving at a full lane waits on a {@link Condition} instead of spinning, in a
 *       {@code while} loop so it re-checks after every wake-up;</li>
 *   <li>each car's stop position is an {@link AtomicInteger}, because the car's own thread
 *       reads it while the lane updates it from another thread.</li>
 * </ul>
 */
public class LaneDequeueLogic {

    /** Most cars one lane holds. A car arriving at a full lane waits for space. */
    static final int CAR_LIMIT = 5;
    /** Distance between waiting cars, in pixels. */
    static final int CAR_GAP = 80;

    private final int stopLinePixel;
    private final Lock lock = new ReentrantLock(true); // fair: first come, first served
    private final Condition notFull = lock.newCondition();
    private final Deque<Permission> queue = new ArrayDeque<>();

    public LaneDequeueLogic(int stopLinePixel) {
        this.stopLinePixel = stopLinePixel;
    }

    /**
     * Joins the back of the queue, waiting while the lane is full.
     *
     * @return where this car must stop: the stop line, or behind the last car in the queue
     */
    public Permission enqueue() throws InterruptedException {
        lock.lock();
        try {
            while (queue.size() >= CAR_LIMIT) {
                notFull.await();
            }
            Permission permission = new Permission(stopLinePixel - queue.size() * CAR_GAP);
            queue.addLast(permission);
            return permission;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Leaves the queue when the car drives into the crossroad. Every car that was behind it
     * moves up one place, and a car waiting for space is woken.
     */
    public void leave(Permission permission) {
        lock.lock();
        try {
            boolean behindTheLeavingCar = false;
            for (Iterator<Permission> it = queue.iterator(); it.hasNext(); ) {
                Permission next = it.next();
                if (next == permission) {
                    it.remove();
                    behindTheLeavingCar = true;
                } else if (behindTheLeavingCar) {
                    next.stopPixel.addAndGet(CAR_GAP);
                }
            }
            if (behindTheLeavingCar) {
                notFull.signalAll();
            }
        } finally {
            lock.unlock();
        }
    }

    /** Number of cars in the queue. Taken under the lock because ArrayDeque is not thread safe. */
    public int size() {
        lock.lock();
        try {
            return queue.size();
        } finally {
            lock.unlock();
        }
    }

    public int stopLinePixel() {
        return stopLinePixel;
    }

    /**
     * Picks the lane with the fewest cars, so traffic spreads across the lanes instead of
     * piling into one at random.
     *
     * @return the lane number, counting from 1 like the rest of the simulation
     */
    static int leastBusy(LaneDequeueLogic[] lanes) {
        int best = 0;
        int fewest = lanes[0].size();
        for (int i = 1; i < lanes.length; i++) {
            int size = lanes[i].size();
            if (size < fewest) {
                fewest = size;
                best = i;
            }
        }
        return best + 1;
    }

    /** A car's place in the queue: the pixel it must stop at, which moves up as cars ahead leave. */
    public static final class Permission {
        private final AtomicInteger stopPixel;

        Permission(int stopPixel) {
            this.stopPixel = new AtomicInteger(stopPixel);
        }

        public int stopPixel() {
            return stopPixel.get();
        }
    }
}
