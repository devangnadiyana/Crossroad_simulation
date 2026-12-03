package mini.projet_dac;

import mini.projet_dac.IntersectionGate.Road;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntersectionGateTest {

    private static final long SHORT_WAIT_MS = 300;

    private static CompletableFuture<Void> async(ThrowingRunnable body) {
        return CompletableFuture.runAsync(() -> {
            try {
                body.run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        });
    }

    private interface ThrowingRunnable {
        void run() throws InterruptedException;
    }

    @Test
    void road1StartsGreenAndTheFirstChangeGivesRoad2Green() throws InterruptedException {
        IntersectionGate gate = new IntersectionGate();

        assertEquals(Road.ROAD_1, gate.greenRoad());
        assertEquals(Road.ROAD_2, gate.switchLights());
        assertEquals(Road.ROAD_1, gate.switchLights());
    }

    @Test
    void aCarAtARedLightWaitsForGreen() throws Exception {
        IntersectionGate gate = new IntersectionGate();
        CompletableFuture<Void> road2Car = async(() -> gate.enter(Road.ROAD_2));

        Thread.sleep(SHORT_WAIT_MS);
        assertFalse(road2Car.isDone(), "road 2 has red, so its car must wait");

        gate.switchLights();
        road2Car.get(5, TimeUnit.SECONDS);
        assertEquals(1, gate.carsInside());
    }

    @Test
    void theLightsDoNotChangeWhileACarIsStillInTheMiddle() throws Exception {
        IntersectionGate gate = new IntersectionGate();
        gate.enter(Road.ROAD_1); // a road 1 car is crossing

        CompletableFuture<Void> lightChange = async(gate::switchLights);
        AtomicBoolean road1CarHasLeft = new AtomicBoolean();
        CompletableFuture<Boolean> road2Car = CompletableFuture.supplyAsync(() -> {
            try {
                gate.enter(Road.ROAD_2);
                return road1CarHasLeft.get();
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        });

        Thread.sleep(SHORT_WAIT_MS);
        assertFalse(lightChange.isDone(), "the change must wait for the intersection to empty");
        assertNull(gate.greenRoad(), "both roads show red while the lights change");
        assertFalse(road2Car.isDone(), "road 2 must not enter while a road 1 car is inside");

        road1CarHasLeft.set(true);
        gate.exit();

        lightChange.get(5, TimeUnit.SECONDS);
        assertTrue(road2Car.get(5, TimeUnit.SECONDS), "road 2 entered only after road 1 had left");
    }

    @Test
    void leavingWithoutEnteringIsAProgrammingError() {
        assertThrows(IllegalStateException.class, () -> new IntersectionGate().exit());
    }

    /**
     * Reproduces the race that made cars collide in the original code, then shows the fixed
     * gate cannot fall into it. Before the fix a car checked for green and counted itself into
     * the intersection in two separate critical sections. If the lights changed in between,
     * the light manager saw an empty intersection and gave the other road green while the car
     * was already on its way in. The test forces exactly that interleaving with latches.
     */
    @Test
    void theOriginalCheckThenActRaceLetCarsFromBothRoadsIn_theFixedGateDoesNot() throws Exception {
        // Before the fix:
        PreFixGate old = new PreFixGate();
        CountDownLatch road1CarSawGreen = new CountDownLatch(1);
        CountDownLatch lightsChanged = new CountDownLatch(1);
        CompletableFuture<Void> road1Car = async(() -> old.enter(Road.ROAD_1, () -> {
            road1CarSawGreen.countDown();
            awaitQuietly(lightsChanged); // the window between the check and the count
        }));

        assertTrue(road1CarSawGreen.await(5, TimeUnit.SECONDS));
        old.switchLights();             // sees no car counted yet, so goes straight to green for road 2
        old.enter(Road.ROAD_2, () -> { });
        lightsChanged.countDown();
        road1Car.get(5, TimeUnit.SECONDS);

        assertEquals(1, old.inside(Road.ROAD_1));
        assertEquals(1, old.inside(Road.ROAD_2));  // both roads in the middle at once: a collision

        // After the fix the check and the count are one step, so the same sequence cannot happen:
        IntersectionGate gate = new IntersectionGate();
        gate.enter(Road.ROAD_1);
        CompletableFuture<Void> lightChange = async(gate::switchLights);
        Thread.sleep(SHORT_WAIT_MS);
        assertFalse(lightChange.isDone(), "the fixed gate waits for the road 1 car to leave");
        gate.exit();
        lightChange.get(5, TimeUnit.SECONDS);
    }

    /**
     * Sixteen car threads (eight per road) make 4,000 crossings while a light thread changes
     * the lights as fast as it can. Every car checks, while it is inside, that no car from the
     * other road is inside too. The test fails on any collision or if the run deadlocks.
     */
    @Test
    void stressTestNoCollisionsAndNoDeadlockUnderConstantLightChanges() {
        int carsPerRoad = 8;
        int crossingsPerCar = 250;
        IntersectionGate gate = new IntersectionGate();
        AtomicIntegerArray insideByRoad = new AtomicIntegerArray(2);
        AtomicInteger collisions = new AtomicInteger();
        AtomicInteger crossings = new AtomicInteger();
        AtomicInteger lightChanges = new AtomicInteger();
        AtomicBoolean carsFinished = new AtomicBoolean();

        assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
            ExecutorService pool = Executors.newFixedThreadPool(2 * carsPerRoad + 1);
            CompletableFuture<Void> lights = CompletableFuture.runAsync(() -> {
                try {
                    while (!carsFinished.get()) {
                        gate.switchLights();
                        lightChanges.incrementAndGet();
                        Thread.sleep(0, 200_000);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, pool);

            List<CompletableFuture<Void>> cars = new ArrayList<>();
            for (Road road : Road.values()) {
                for (int c = 0; c < carsPerRoad; c++) {
                    cars.add(CompletableFuture.runAsync(() -> {
                        int mine = road.ordinal();
                        int theirs = road.other().ordinal();
                        try {
                            for (int i = 0; i < crossingsPerCar; i++) {
                                gate.enter(road);
                                insideByRoad.incrementAndGet(mine);
                                if (insideByRoad.get(theirs) != 0) {
                                    collisions.incrementAndGet();
                                }
                                Thread.yield();
                                insideByRoad.decrementAndGet(mine);
                                gate.exit();
                                crossings.incrementAndGet();
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }, pool));
                }
            }
            CompletableFuture.allOf(cars.toArray(CompletableFuture[]::new)).join();
            carsFinished.set(true);
            lights.join();
            pool.shutdown();
        });

        assertEquals(2 * carsPerRoad * crossingsPerCar, crossings.get());
        assertEquals(0, collisions.get(), "cars from both roads were in the intersection at once");
        assertEquals(0, gate.carsInside());
        assertTrue(lightChanges.get() > 10, "the lights should have changed many times");
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * The intersection logic as it was before the fix: the green check and the count of cars
     * in the middle are two separate critical sections. Kept only to show the race.
     */
    private static final class PreFixGate {
        private final ReentrantLock lock = new ReentrantLock();
        private final Condition changed = lock.newCondition();
        private final int[] insideByRoad = new int[2];
        private Road green = Road.ROAD_1;
        private int carsInside;

        void enter(Road road, Runnable betweenCheckAndCount) throws InterruptedException {
            lock.lock();
            try {
                while (green != road) {
                    changed.await();
                }
            } finally {
                lock.unlock();
            }
            betweenCheckAndCount.run();
            lock.lock();
            try {
                carsInside++;
                insideByRoad[road.ordinal()]++;
            } finally {
                lock.unlock();
            }
        }

        void switchLights() throws InterruptedException {
            lock.lock();
            try {
                Road next = green.other();
                green = null;
                while (carsInside != 0) {
                    changed.await();
                }
                green = next;
                changed.signalAll();
            } finally {
                lock.unlock();
            }
        }

        int inside(Road road) {
            lock.lock();
            try {
                return insideByRoad[road.ordinal()];
            } finally {
                lock.unlock();
            }
        }
    }
}
