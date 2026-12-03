//my comments and modification with this pattern  = //--------------------------------------------
package mini.projet_dac;

import javax.swing.JPanel;

import static mini.projet_dac.MiniProjet_DAC.*;
//import static mini.projet_dac.MiniProjet_DAC.Lane2Wait;
//import static mini.projet_dac.MiniProjet_DAC.permitAllocationLock2;
//import static mini.projet_dac.MiniProjet_DAC.positionPermitVoie2;

//voiture v1_v2, and v2_v1 has no makor modification just addition of permission and lane getting logic
public class voitureV2_V1 extends Thread{
    
    //<editor-fold defaultstate="collapsed" desc="Variables Declaration">
    JPanel car;
    int p;
    int vitess;
    carrefourManager gestionnaire;
    //int stopX;//
    LaneDequeueLogic lane;//p-------------------------
    LaneDequeueLogic.permission permission;//p---------------------
    //</editor-fold>
    
    public voitureV2_V1(carrefourManager gestionnaire, JPanel Car, int p, int vitess, LaneDequeueLogic lane, LaneDequeueLogic.permission permission){
        this.car = Car;
        this.p = p;
        this.vitess = vitess;
        this.gestionnaire =gestionnaire;
        this.lane = lane;//p-------------------------
        this.permission = permission;//p------------------
        //this.stopX = stopX;//p1 store the stop value

    }
    
    public void run(){




        //System.out.println("la voiture sur voie 2");
        carNumberInTheStreet.incrementAndGet();
        gestionnaire.traversee2(car,p,vitess, lane, permission);//p----------------------------------
        carNumberInTheStreet.decrementAndGet();



        if(carCounterInTheStreet!=null)
            carCounterInTheStreet.countDown();
        //System.out.println("la voiture "+matricule+" sortir du voie 2");
    }
}
