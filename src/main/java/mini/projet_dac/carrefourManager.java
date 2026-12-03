package mini.projet_dac;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import javax.swing.JPanel;
import javax.swing.Timer;
import static mini.projet_dac.MiniProjet_DAC.*;

/**
 * Moves the cars across the crossroad and changes the traffic lights.
 *
 * <p>Who may enter the middle of the crossroad is decided by {@link IntersectionGate}; where
 * each car stops in its lane is decided by {@link LaneDequeueLogic}. This class does the
 * on-screen movement and keeps the light icons and the countdown in step with the gate.
 */
public class carrefourManager {

    /** Counts down the seconds until the lights change. */
    static Timer mytimer = new Timer(1000, new ActionListener() {
        @Override
        public void actionPerformed(ActionEvent e) {
            if (!stopButtonIsActive.get()) {
                seconds.decrementAndGet();
                if (seconds.get() == 0) {
                    seconds.set(duree_de_feu.get() / 1000);
                }
                lightTimer.setText(String.valueOf(seconds.get()));
            }
        }
    });

    /** Guards the lights and the timer. The gate uses the same lock for its own state. */
    static final ReentrantLock verro = new ReentrantLock();
    /** Signalled by the settings panel once a new light duration may be applied. */
    static Condition mainRestartTimer = verro.newCondition();
    /** True while a light-duration change is waiting to be applied. */
    static AtomicBoolean mainStopedTheTimer = new AtomicBoolean(false);

    /**
     * Threads paused by STOP wait here until START releases them. A fair semaphore hands out
     * permits in arrival order, which a lock's condition does not guarantee.
     */
    static Semaphore restart = new Semaphore(0, true);

    private final IntersectionGate gate = new IntersectionGate(verro);

    /** x position of each of road 1's four lanes, and y position of each of road 2's. */
    int[] voie1PositionPossible = {420, 470, 530, 580};
    int[] voie2PositionPossible = {327, 369, 457, 500};

    /** Where each road leaves the intersection, and where it leaves the screen. */
    private static final int ROAD_1_EXIT = 555;
    private static final int ROAD_1_END = 830;
    private static final int ROAD_2_EXIT = 640;
    private static final int ROAD_2_END = 1035;

    /**
     * Changes the lights. Called by the light manager every light duration. Both roads show
     * orange until the gate reports the intersection empty, then the other road turns green.
     */
    public void Intersection() {
        waitWhilePaused();
        verro.lock();
        try {
            if (mytimer.isRunning()) {
                mytimer.stop();
                showLights(null);
            }
            showLights(gate.switchLights());

            if (mainStopedTheTimer.get()) { // a new light duration is waiting to be applied
                mainRestartTimer.await();
            }
            seconds.set(duree_de_feu.get() / 1000);
            lightTimer.setText(String.valueOf(seconds.get()));
            mytimer.start();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            verro.unlock();
        }
    }

    /** Drives a car down road 1 (top to bottom) in lane {@code lane}. */
    public void traversee1(JPanel car, int lane, int speed, LaneDequeueLogic laneQueue,
                           LaneDequeueLogic.Permission permission) {
        drive(IntersectionGate.Road.ROAD_1, car, lane, speed, laneQueue, permission);
    }

    /** Drives a car along road 2 (left to right) in lane {@code lane}. */
    public void traversee2(JPanel car, int lane, int speed, LaneDequeueLogic laneQueue,
                           LaneDequeueLogic.Permission permission) {
        drive(IntersectionGate.Road.ROAD_2, car, lane, speed, laneQueue, permission);
    }

    /**
     * One car's journey: drive up to its stop pixel, wait there until it reaches the front of
     * the lane, wait for green, cross, and drive off the screen. {@code speed} is the delay in
     * milliseconds between one-pixel steps.
     */
    private void drive(IntersectionGate.Road road, JPanel car, int lane, int speed,
                       LaneDequeueLogic laneQueue, LaneDequeueLogic.Permission permission) {
        boolean road1 = road == IntersectionGate.Road.ROAD_1;
        int exit = road1 ? ROAD_1_EXIT : ROAD_2_EXIT;
        int end = road1 ? ROAD_1_END : ROAD_2_END;
        try {
            boolean crossed = false;
            for (int position = -60; position < end; position++) {
                waitWhilePaused();
                if (!crossed) {
                    // >= rather than ==: a car must never roll past its stop pixel, even if it
                    // moved since the last check.
                    int stop = permission.stopPixel();
                    if (position >= stop) {
                        position = stop;
                        place(road, car, lane, position);
                        if (stop != laneQueue.stopLinePixel()) {
                            // Not at the front yet. Wait a tick and look again: the stop pixel
                            // moves up when the car ahead leaves.
                            Thread.sleep(speed);
                            continue;
                        }
                        // At the stop line: wait for green and count in, as one atomic step.
                        gate.enter(road);
                        laneQueue.leave(permission);
                        cross(road, car, lane, position, exit, speed);
                        position = exit;
                        gate.exit();
                        crossed = true;
                    }
                }
                place(road, car, lane, position);
                Thread.sleep(speed);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /** Moves the car through the middle of the crossroad, from {@code from} to {@code exit}. */
    private void cross(IntersectionGate.Road road, JPanel car, int lane, int from, int exit, int speed)
            throws InterruptedException {
        for (int position = from; position < exit; position++) {
            waitWhilePaused();
            place(road, car, lane, position);
            Thread.sleep(speed);
        }
    }

    private void place(IntersectionGate.Road road, JPanel car, int lane, int position) {
        if (road == IntersectionGate.Road.ROAD_1) {
            car.setBounds(voie1PositionPossible[lane - 1], position, 30, 60);
        } else {
            car.setBounds(position, voie2PositionPossible[lane - 1], 60, 30);
        }
    }

    /** Lights for each road: orange on both while changing ({@code green} null), else green and red. */
    private static void showLights(IntersectionGate.Road green) {
        boolean changing = green == null;
        feuVoie1Orange.setEnabled(changing);
        feuVoie2Orange.setEnabled(changing);
        feuVoie1Green.setEnabled(green == IntersectionGate.Road.ROAD_1);
        feuVoie2Red.setEnabled(green == IntersectionGate.Road.ROAD_1);
        feuVoie1Red.setEnabled(green == IntersectionGate.Road.ROAD_2);
        feuVoie2Green.setEnabled(green == IntersectionGate.Road.ROAD_2);
    }

    /** Blocks while STOP is pressed, until START releases the semaphore. */
    private static void waitWhilePaused() {
        if (stopButtonIsActive.get()) {
            try {
                restart.acquire();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
