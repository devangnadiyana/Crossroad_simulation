package mini.projet_dac;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static mini.projet_dac.LaneDequeueLogic.CAR_GAP;
import static mini.projet_dac.LaneDequeueLogic.CAR_LIMIT;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaneDequeueLogicTest {

    private static final int STOP_LINE = 225;

    private static int[] stopPixels(List<LaneDequeueLogic.Permission> permissions) {
        return permissions.stream().mapToInt(LaneDequeueLogic.Permission::stopPixel).toArray();
    }

    /** Waits until {@code thread} is parked (blocked on the lane), failing after a few seconds. */
    private static void awaitBlocked(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.WAITING) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError(thread.getName() + " never blocked, state " + thread.getState());
            }
            Thread.sleep(5);
        }
    }

    @Test
    void firstCarStopsAtTheLineAndEachNextOneFurtherBack() throws InterruptedException {
        LaneDequeueLogic lane = new LaneDequeueLogic(STOP_LINE);
        List<LaneDequeueLogic.Permission> cars = new ArrayList<>();
        for (int i = 0; i < CAR_LIMIT; i++) {
            cars.add(lane.enqueue());
        }

        assertArrayEquals(new int[] {225, 145, 65, -15, -95}, stopPixels(cars));
        assertEquals(CAR_LIMIT, lane.size());
    }

    @Test
    void whenTheFrontCarLeavesEveryCarBehindMovesUpOnePlace() throws InterruptedException {
        LaneDequeueLogic lane = new LaneDequeueLogic(STOP_LINE);
        LaneDequeueLogic.Permission front = lane.enqueue();
        LaneDequeueLogic.Permission second = lane.enqueue();
        LaneDequeueLogic.Permission third = lane.enqueue();

        lane.leave(front);

        assertEquals(STOP_LINE, second.stopPixel());
        assertEquals(STOP_LINE - CAR_GAP, third.stopPixel());
        assertEquals(2, lane.size());
        assertEquals(STOP_LINE - 2 * CAR_GAP, lane.enqueue().stopPixel());
    }

    @Test
    void aCarLeavingFromTheMiddleOnlyMovesTheCarsBehindIt() throws InterruptedException {
        LaneDequeueLogic lane = new LaneDequeueLogic(STOP_LINE);
        LaneDequeueLogic.Permission front = lane.enqueue();
        LaneDequeueLogic.Permission middle = lane.enqueue();
        LaneDequeueLogic.Permission back = lane.enqueue();

        lane.leave(middle);

        assertEquals(STOP_LINE, front.stopPixel(), "the car in front must not be pushed past the line");
        assertEquals(STOP_LINE - CAR_GAP, back.stopPixel());
    }

    @Test
    void leavingTwiceChangesNothing() throws InterruptedException {
        LaneDequeueLogic lane = new LaneDequeueLogic(STOP_LINE);
        LaneDequeueLogic.Permission front = lane.enqueue();
        LaneDequeueLogic.Permission second = lane.enqueue();

        lane.leave(front);
        lane.leave(front);

        assertEquals(STOP_LINE, second.stopPixel());
        assertEquals(1, lane.size());
    }

    @Test
    void aCarArrivingAtAFullLaneWaitsUntilACarLeaves() throws Exception {
        LaneDequeueLogic lane = new LaneDequeueLogic(STOP_LINE);
        List<LaneDequeueLogic.Permission> cars = new ArrayList<>();
        for (int i = 0; i < CAR_LIMIT; i++) {
            cars.add(lane.enqueue());
        }

        AtomicReference<LaneDequeueLogic.Permission> sixth = new AtomicReference<>();
        Thread waiting = new Thread(() -> {
            try {
                sixth.set(lane.enqueue());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "sixth car");
        waiting.start();
        awaitBlocked(waiting);
        assertEquals(CAR_LIMIT, lane.size());

        lane.leave(cars.get(0));
        waiting.join(5_000);

        assertFalse(waiting.isAlive(), "the waiting car should get in once there is space");
        assertEquals(STOP_LINE - (CAR_LIMIT - 1) * CAR_GAP, sixth.get().stopPixel());
    }

    @Test
    void carsWaitingForSpaceGetInInTheOrderTheyArrived() throws Exception {
        LaneDequeueLogic lane = new LaneDequeueLogic(STOP_LINE);
        List<LaneDequeueLogic.Permission> cars = new ArrayList<>();
        for (int i = 0; i < CAR_LIMIT; i++) {
            cars.add(lane.enqueue());
        }

        ConcurrentLinkedQueue<String> admitted = new ConcurrentLinkedQueue<>();
        List<Thread> waiting = new ArrayList<>();
        for (String name : List.of("A", "B", "C")) {
            Thread car = new Thread(() -> {
                try {
                    lane.enqueue();
                    admitted.add(name);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, name);
            car.start();
            awaitBlocked(car); // start the next one only once this one is queued
            waiting.add(car);
        }

        for (int i = 0; i < 3; i++) {
            lane.leave(cars.get(i));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (admitted.size() < i + 1 && System.nanoTime() < deadline) {
                Thread.sleep(5);
            }
        }
        for (Thread car : waiting) {
            car.join(5_000);
        }

        assertEquals(List.of("A", "B", "C"), List.copyOf(admitted));
    }

    @Test
    void theLeastBusyLaneIsChosenCountingFromOne() throws InterruptedException {
        LaneDequeueLogic[] lanes = {
                new LaneDequeueLogic(STOP_LINE), new LaneDequeueLogic(STOP_LINE),
                new LaneDequeueLogic(STOP_LINE), new LaneDequeueLogic(STOP_LINE)};
        lanes[0].enqueue();
        lanes[0].enqueue();
        lanes[2].enqueue();

        assertEquals(2, LaneDequeueLogic.leastBusy(lanes));
        lanes[1].enqueue();
        assertEquals(4, LaneDequeueLogic.leastBusy(lanes));
    }

    /**
     * 3,000 cars from 12 threads go through one lane as fast as they can. Each car waits for
     * its stop pixel to reach the line, then drives off. The test fails if two cars are ever
     * at the stop line at once (a collision), a car is told to stop anywhere other than a
     * queue position, the lane holds more than five cars, or the run deadlocks.
     */
    @Test
    void stressTestNoCollisionsNoOvercrowdingNoDeadlock() {
        int threads = 12;
        int carsPerThread = 250;
        LaneDequeueLogic lane = new LaneDequeueLogic(STOP_LINE);
        AtomicReference<String> carAtTheLine = new AtomicReference<>();
        AtomicInteger collisions = new AtomicInteger();
        AtomicInteger badPositions = new AtomicInteger();
        AtomicInteger mostCarsSeen = new AtomicInteger();
        AtomicInteger carsThrough = new AtomicInteger();

        assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
            ExecutorService pool = Executors.newFixedThreadPool(threads + 1);
            CompletableFuture<?> monitor = CompletableFuture.runAsync(() -> {
                while (carsThrough.get() < threads * carsPerThread) {
                    mostCarsSeen.accumulateAndGet(lane.size(), Math::max);
                    Thread.yield();
                }
            }, pool);

            List<CompletableFuture<?>> drivers = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                int thread = t;
                drivers.add(CompletableFuture.runAsync(() -> {
                    for (int c = 0; c < carsPerThread; c++) {
                        String car = thread + "-" + c;
                        try {
                            LaneDequeueLogic.Permission permission = lane.enqueue();
                            while (true) {
                                int stop = permission.stopPixel();
                                int placesBack = (STOP_LINE - stop) / CAR_GAP;
                                if ((STOP_LINE - stop) % CAR_GAP != 0 || placesBack < 0 || placesBack >= CAR_LIMIT) {
                                    badPositions.incrementAndGet();
                                }
                                if (stop == STOP_LINE) {
                                    if (!carAtTheLine.compareAndSet(null, car)) {
                                        collisions.incrementAndGet();
                                    }
                                    carAtTheLine.compareAndSet(car, null);
                                    lane.leave(permission);
                                    break;
                                }
                                Thread.yield(); // let the car in front drive off
                            }
                            carsThrough.incrementAndGet();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                }, pool));
            }
            CompletableFuture.allOf(drivers.toArray(CompletableFuture[]::new)).join();
            monitor.join();
            pool.shutdown();
        });

        assertEquals(threads * carsPerThread, carsThrough.get());
        assertEquals(0, collisions.get(), "two cars were at the stop line at once");
        assertEquals(0, badPositions.get(), "a car was told to stop between queue positions");
        assertTrue(mostCarsSeen.get() <= CAR_LIMIT, "lane held " + mostCarsSeen.get() + " cars");
        assertEquals(0, lane.size());
    }
}
