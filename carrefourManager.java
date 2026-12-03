package mini.projet_dac;
//my comments and modification with this pattern(below, between, beside)  = //--------------------------------------------

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JPanel;
import javax.swing.Timer;
import static mini.projet_dac.MiniProjet_DAC.*;

public class carrefourManager {

    //<editor-fold defaultstate="collapsed" desc="Variables Declaration">

    static Timer mytimer = new Timer(1000, new ActionListener() {
        @Override
        public void actionPerformed(ActionEvent e) {

            if(!stopButtonIsActive.get()){

                seconds.decrementAndGet();
                if (seconds.get() == 0) {
                    seconds.set(duree_de_feu.get() / 1000);
                }
                lightTimer.setText(String.valueOf(seconds.get()));
            }
        }
    });

    static Lock verro = new ReentrantLock();
    Condition feuVertVoie1 = verro.newCondition();
    Condition feuVertVoie2 = verro.newCondition();
    Condition voie2_Cars_In_Intersection = verro.newCondition();
    Condition voie1_Cars_In_Intersection = verro.newCondition();
    boolean feuVert1 = true;
    boolean feuVert2 = false;
    int nmbrVoitureIntersection = 0;

    static Condition mainRestartTimer = verro.newCondition(); //to test if light duration changes than wait until to be applied
    static AtomicBoolean mainStopedTheTimer = new AtomicBoolean(false);  //this is used when you change the light duration


    /* //this was when we used locks
    static Lock verro2 = new ReentrantLock();
    static Condition restart = verro2.newCondition();
    */
    static Semaphore restart = new Semaphore(0,true);

    int[] voie1PositionPossible = {420, 470, 530, 580};
    int[] voie2PositionPossible = {327, 369, 457, 500};

    //p these arrays were used before for the old stop pixel system before now lanedequeuelogic takes that job-------------------------------
    int[] voit1stopPosition = {225, 225, 225, 225};
    AtomicIntegerArray voit1stopPositionAtomic = new AtomicIntegerArray(voit1stopPosition);
    int[] voit2stopPosition = {310, 310, 310, 310};
    AtomicIntegerArray voit2stopPositionAtomic = new AtomicIntegerArray(voit2stopPosition);

    //</editor-fold>

    public void Intersection() {
        /*  //this was when we used locks
        verro2.lock();
        try{
            if(stopButtonIsActive.get()){
                restart.await();
            }
        }catch(InterruptedException ex){
                    System.out.println(ex.getMessage());
        }finally{
            verro2.unlock();
        }
        */

        try {
            if(stopButtonIsActive.get()){
                    restart.acquire();
            }
        } catch (InterruptedException ex) {
               System.out.println(ex.getMessage());
        }

        verro.lock();
        try {
            if (mytimer.isRunning()) {
                mytimer.stop();
                feuVoie1Orange.setEnabled(true);
                feuVoie2Orange.setEnabled(true);
                feuVoie1Green.setEnabled(false);
                feuVoie2Red.setEnabled(false);
                feuVoie1Red.setEnabled(false);
                feuVoie2Green.setEnabled(false);
            }

            if (feuVert1) {

                feuVert1 = false;
                /*p2---------------------------------------------------------------------------------------------------------------------------

                problem: if last car finishes and signals during a brief window before manager call await, signal can
                go into empty stage and wait forever

                I have changed the condition from from if(nmb....) to while()
                because since we can see await() here it means, this is a condition, and it releases the lock
                and since this part is related to the signals, if the signal arrives before calling await
                it can go lost, so a while being more active can recheck after every wakeup. and if the time was zero(true)
                no need to wait at all

                 *///-----------------------------------------------------------------------------------------------------------------
                while (nmbrVoitureIntersection != 0) {//p2
                    voie1_Cars_In_Intersection.await();
                }

                feuVert2 = true;
                feuVoie1Orange.setEnabled(false);
                feuVoie2Orange.setEnabled(false);
                feuVoie1Green.setEnabled(false);
                feuVoie2Red.setEnabled(false);
                feuVoie1Red.setEnabled(true);
                feuVoie2Green.setEnabled(true);
                feuVertVoie2.signalAll();

            } else {

                feuVert2 = false;

                while(nmbrVoitureIntersection != 0) {//p2 same reason as above
                    voie2_Cars_In_Intersection.await();
                }

                feuVert1 = true;
                feuVoie1Orange.setEnabled(false);
                feuVoie2Orange.setEnabled(false);
                feuVoie1Green.setEnabled(true);
                feuVoie2Red.setEnabled(true);
                feuVoie1Red.setEnabled(false);
                feuVoie2Green.setEnabled(false);
                feuVertVoie1.signalAll();
            }

            if (mainStopedTheTimer.get()) {//if the main change light duration
                mainRestartTimer.await();
            }
            seconds.set(duree_de_feu.get() / 1000);
            lightTimer.setText(String.valueOf(seconds.get()));
            mytimer.start();

        } catch (InterruptedException ex) {
            System.out.println(ex.getMessage());
        } finally {
            verro.unlock();
        }
    }

    public void traversee1(JPanel C, int p, int vitess, LaneDequeueLogic lane, LaneDequeueLogic.permission permission) {//p1--------------------------------------------------
    /*----------------------------------------------------------------------------------------------------------------------------------
    This method and traversee two has some variables 3rd in the bracket is the lanedequeue logic for calling
    leave(), permission is for stop position pixel
     *///-------------------------------------------------------------------------------------------------
        try {
            boolean carCrossed = false; //p1 to make sure that gate check is fired only one time--------------------------------------------------------------------------------
            for (int j = -60; j < 830; j++) {
                //this if loop has no use now
                if (voit1stopPositionAtomic.get(p - 1) == -95) {
                    break;
                }
                try {
                    if (stopButtonIsActive.get()) {
                        restart.acquire();
                    }
                } catch (InterruptedException ex) {
                    System.out.println(ex.getMessage());
                }
                /*
                verro2.lock();
                try{
                    if(stopButtonIsActive.get()){
                        restart.await();
                    }
                }finally{
                    verro2.unlock();
                }
                */

                /*//--------------------------------------------------------------------------------------------------------------------------------
                p1
                >=instead of ==, to use car's own private value, because car is incrementing a pixel every tick
                so there is a possibility it never meets(passes) the stopping pixel value and therefore can just break the signal on
                red light in both roads therefore adding '>' gives better flexibility check to follow the rule


                 */
                /*
                
                 *///--------------------------------------------------------------------------------------------------------------------
                if (!carCrossed) {//p

                    //pnew
                    int currentStop = permission.getStopPixel();

                    if (j >= currentStop) {
                        j = currentStop;
                        /*
                        225 is the prelimnary stopline for the red signal for road 1
                        so this simply helps car recognise ig not 225, they are at 2nd or 3rd so
                        on position
                         */
                        if (currentStop != 225) {
                            /*
                            The car stops on stop pixel, when a car ahead leaves, currentstop read
                            changs and car moves forward. So basically sleep one tick-restart loop
                             */
                            C.setBounds(voie1PositionPossible[p - 1], j, 30, 60);
                            Thread.sleep(vitess);
                            continue;
                        }
                        //padd becasue the cars were not appearing to wait at stop line waiting,
                        //only suddenly being released when signal turns green
                        C.setBounds(voie1PositionPossible[p - 1], j, 30, 60);
                        //----------------------------------------------------------------------------------------------------------





                    //j = stopY;//p1 snapping to exact stop line allocated


                    //changerStopPositionVoie1(p,true);
                    /*p---------------------------------------------------------------------------------------------------
                    problem: numbervoitureintersetion was not in the same lock
                    so lock was release between gate check and counter increment which will lead to collission
                    as lightmanager can change the light between a car observing green alongwith a car actually going
                    towards the intersection, by adding nybrvoitureintersection inside the lock race condition is closed
                    and both operations happen atomically together

                     *///-----------------------------------------------------------------------------------------------------------------
                    //voit1stopPositionAtomic.set(p - 1, voit1stopPositionAtomic.get(p - 1) - 80);
                    verro.lock();
                    try {
                        while (!feuVert1) {
                            feuVertVoie1.await();

                        }
                        nmbrVoitureIntersection++;//p3<--------------------------------------------------------------------------------------------
                    } finally {
                        verro.unlock();
                    }

                    //p-----------------------------------------------------------------------------------------------------------------
                        /*
                        car remove itself from queue here. and the car behind forward by 80 pixel as
                        the leave() method logic states
                         */
                    lane.leave(permission);
                    //------------------------------------------------------------------------------------------------------------


                    circuler("Voie 1", C, p, j, vitess);

                    verro.lock();
                    try {
                        j = 555;
                        nmbrVoitureIntersection--;
                        if (nmbrVoitureIntersection == 0 && !feuVert1) {
                            voie1_Cars_In_Intersection.signal();
                        }
                    } finally {
                        verro.unlock();
                    }
                    carCrossed = true;
                }
            }

                C.setBounds(voie1PositionPossible[p - 1], j, 30, 60); //p%80 pour regler la position de la voiture dans la rue(gauche ,droite,centre)
                Thread.sleep(vitess);
            }

        } catch (InterruptedException ex) {
            Logger.getLogger(carrefourManager.class.getName()).log(Level.SEVERE, null, ex);
        }

    }

    //same logic mirror of tranversee1
    public void traversee2(JPanel C, int p, int vitess, LaneDequeueLogic lane, LaneDequeueLogic.permission permission) {

        try {
            boolean carCrossed = false;

            for (int j = -60; j < 1035; j++) {

                if (voit2stopPositionAtomic.get(p - 1) == -90) {
                    break;
                }
                try {
                    if(stopButtonIsActive.get()){
                            restart.acquire();
                    }
                } catch (InterruptedException ex) {
                       System.out.println(ex.getMessage());
                }
                /*
                verro2.lock();
                try{
                    if(stopButtonIsActive.get()){
                        restart.await();
                    }
                }finally{
                    verro2.unlock();
                }
                */
            if(!carCrossed) {
                int currentStop = permission.getStopPixel();
                if (j >= currentStop) {
                    j = currentStop;

                    if (currentStop != 310) {
                        C.setBounds(j, voie2PositionPossible[p - 1], 60, 30);
                        Thread.sleep(vitess);
                        continue;
                    }

                    //padd becasue the cars were not appearing to wait at stop line waiting,
                    //only suddenly being released when signal turns green
                    C.setBounds(j, voie2PositionPossible[p - 1], 60, 30);

                    //C.setBounds(j, voie2PositionPossible[p - 1], 60, 30);


                    /*
                    tthis is one of the reason to collide
                     */
                    //changerStopPositionVoie2(p,true);
                    //voit2stopPositionAtomic.set(p - 1, voit2stopPositionAtomic.get(p - 1) - 80);
                    verro.lock();
                    try {
                        while (!feuVert2) {
                            feuVertVoie2.await();

                        }
                        nmbrVoitureIntersection++;//p3- moved inside the lock

                    } finally {
                        verro.unlock();
                    }
                    lane.leave(permission);

                    circuler("Voie 2", C, p, j, vitess);
                    verro.lock();
                    try {
                        j = 640;
                        nmbrVoitureIntersection--;
                        if (nmbrVoitureIntersection == 0 && !feuVert2) {
                            voie2_Cars_In_Intersection.signal();
                        }
                    } finally {
                        verro.unlock();
                    }
                    carCrossed = true;//p1 dont trigger gate
                }
            }
                C.setBounds(j, voie2PositionPossible[p - 1], 60, 30);
                Thread.sleep(vitess);
            }

        } catch (InterruptedException ex) {
            Logger.getLogger(carrefourManager.class.getName()).log(Level.SEVERE, null, ex);
        }

    }

    public void circuler(String laVoie, JPanel C, int p, int possitionCirculation, int vitess) {

        try {
            if (laVoie.equals("Voie 1")) {

                voit1stopPositionAtomic.set(p - 1, voit1stopPositionAtomic.get(p - 1) + 80);
                for (int j = possitionCirculation; j < 555; j++) {// --> 555 la fin de carrfeur
                    try {
                        if(stopButtonIsActive.get()){
                                restart.acquire();
                        }
                    } catch (InterruptedException ex) {
                           System.out.println(ex.getMessage());
                    }
                    /*
                    verro2.lock();
                    try{
                        if(stopButtonIsActive.get()){
                            restart.await();
                        }
                    }finally{
                        verro2.unlock();
                    }
                    */
                    C.setBounds(voie1PositionPossible[p - 1], j, 30, 60);
                    Thread.sleep(vitess);
                }
            } else if (laVoie.equals("Voie 2")) {

                voit2stopPositionAtomic.set(p - 1, voit2stopPositionAtomic.get(p - 1) + 80);
                for (int j = possitionCirculation; j < 640; j++) {// --> 640 la fin de carrfeur
                    try {
                        if(stopButtonIsActive.get()){
                                restart.acquire();
                        }
                    } catch (InterruptedException ex) {
                           System.out.println(ex.getMessage());
                    }
                    /*
                    verro2.lock();
                    try{
                        if(stopButtonIsActive.get()){
                            restart.await();
                        }
                    }finally{
                        verro2.unlock();
                    }
                    */
                    C.setBounds(j, voie2PositionPossible[p - 1], 60, 30);
                    Thread.sleep(vitess);
                }
            }

        } catch (InterruptedException ex) {
            Logger.getLogger(carrefourManager.class.getName()).log(Level.SEVERE, null, ex);
        }

    }

}
