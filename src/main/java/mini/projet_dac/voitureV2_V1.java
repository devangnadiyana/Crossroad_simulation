package mini.projet_dac;

import javax.swing.JPanel;

import static mini.projet_dac.MiniProjet_DAC.*;

/** A car on road 2. Each car is its own thread, and drives once across the crossroad. */
public class voitureV2_V1 extends Thread {

    int p;
    int vitess;
    carrefourManager gestionnaire;
    JPanel car;
    LaneDequeueLogic lane;
    LaneDequeueLogic.Permission permission;

    /**
     * @param p          lane number, 1 to 4
     * @param vitess     delay in milliseconds between one-pixel steps
     * @param lane       the queue of the lane the car drives in
     * @param permission the car's place in that queue, which says where it must stop
     */
    public voitureV2_V1(carrefourManager gestionnaire, JPanel car, int p, int vitess,
                  LaneDequeueLogic lane, LaneDequeueLogic.Permission permission) {
        this.car = car;
        this.p = p;
        this.vitess = vitess;
        this.gestionnaire = gestionnaire;
        this.lane = lane;
        this.permission = permission;
    }

    @Override
    public void run() {
        carNumberInTheStreet.incrementAndGet();
        gestionnaire.traversee2(car, p, vitess, lane, permission);
        carNumberInTheStreet.decrementAndGet();

        if (carCounterInTheStreet != null) {
            carCounterInTheStreet.countDown();
        }
    }
}
