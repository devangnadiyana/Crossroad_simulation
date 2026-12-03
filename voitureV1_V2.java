//my comments and modification with this pattern  = //--------------------------------------------

package mini.projet_dac;

import javax.swing.JPanel;

import static mini.projet_dac.MiniProjet_DAC.*;
//import static mini.projet_dac.MiniProjet_DAC.Lane1Wait;
//import static mini.projet_dac.MiniProjet_DAC.permitAllocationLock1;
//import static mini.projet_dac.MiniProjet_DAC.positionPermitVoie1;


public class voitureV1_V2 extends Thread {
    
    //<editor-fold defaultstate="collapsed" desc="Variables Declaration">
    int matricule;
    int p;
    int vitess;
    carrefourManager gestionnaire;
    JPanel car;
    LaneDequeueLogic lane;//p
    LaneDequeueLogic.permission permission;//p

    //</editor-fold>
    
    public voitureV1_V2(carrefourManager gestionnaire, JPanel Car, int p, int vitess, LaneDequeueLogic lane, LaneDequeueLogic.permission permission){
        this.car = Car;
        this.p = p;
        this.vitess = vitess;
        this.gestionnaire =gestionnaire;
        this.lane = lane;//p----------------------------
        this.permission = permission;//p----------------------
    }
    
    public void run(){



        //System.out.println("la voiture sur voie 1");
        carNumberInTheStreet.incrementAndGet();
        gestionnaire.traversee1(car,p,vitess, lane, permission);//p-------------------------
        carNumberInTheStreet.decrementAndGet();



        if(carCounterInTheStreet!=null)
            carCounterInTheStreet.countDown();
        //System.out.println("la voiture "+matricule+" sortir du voie 1");
    }
}
