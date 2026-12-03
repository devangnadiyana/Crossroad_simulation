package mini.projet_dac;
//every comment and modification and everything is mine here

import java.util.concurrent.locks.*;
import java.util.concurrent.atomic.*;
import java.util.Deque;
import java.util.ArrayDeque;


public class LaneDequeueLogic {
    /*
This class manages the queue(line) of cars on a particular lane
I made this seperately becuase, no matter how much I tried either I could see cars not stopping at
stopline properly, they would stop few pixels behind the defined stop line pixel, or only one car appearing on a lane or cars colliding, so I created a seperate class
to define every single rule and logic properly here to make sure the car have some clear sense of rules
functioning as an independent seperate thread in the system and on the graphic simulation
     */

    static final int carLimit = 5;// this finalises maximum 5 cars in a particular lane
    static final int carGap = 80;//gap between each car(measuerd in pixel)

    private final int stoppingLinePixel;// the main stop line--------------------
    private final Lock lock = new ReentrantLock(true);//enablinf FIFO--------------------
   //notfull.await will be called when the array is full and thus car thread can sleep thats why condition used
    private final Condition notFull = lock.newCondition();//

    // Arraydeque is a better choice then any other type here as it allows adding/removing from both ends
    private final Deque<permission>  queue = new ArrayDeque<>();

    public LaneDequeueLogic(int stoppingLinePixel){
        this.stoppingLinePixel = stoppingLinePixel;
    }

    /*
    This methodis for when a car wants to enter a lane, it gets a 'permission'
    The try loop inside, clarifies if the queue is full(ie carLimit = 5) sleep, and wait
    till position available. I used while to intentially make the loop recheck spuriously so
    their is no race like multiple cars being wake up at the same time trying to enter and overlap

    queue.sie is again first car stop at the stop line number, second 80 pixel behind and so on+80


     */
    public permission enqueue() throws InterruptedException{
        lock.lock();
        try{
            while(queue.size()>= carLimit){
                notFull.await();
            }
            int position = queue.size();
            permission p = new permission(stoppingLinePixel - position*carGap);//giving the exact pixel for the car to stop
            queue.addLast(p);//add to the back permission
            return p;//permission
        }finally {
            lock.unlock();
        }
    }

    /*
    This method is called by the car when the light turns green, the car passess according to
    its permission number pixel to ensure proper-sophisticated collission free movement
    pe inside the queue.remove bracket ensures the above request

    signal all to wakeup every car sleeping in the wait room,
     */

    public void leave(permission pe){
        lock.lock();
        try{
            queue.remove(pe);
            for (permission p : queue){
                p.stopPixel.addAndGet(carGap);
            }
            notFull.signalAll();
        }finally {
            lock.unlock();
        }
    }
//this method how many cars are there on the road, it is used by the  Leastnum counting variables which
// ensures load balancing
    public int size(){
        lock.lock();// locked because arraydequeue is not thread safe, lock will ensure atomic behaviour
        try {
            return queue.size();
        }finally {
            lock.unlock();
        }
    }
/*
permission is a pass each car hold, inspired by fifo analogy,
 calculations defined in above methods, this is a nested class for organising

 */
    public static final class permission{
        /*

         */
        final AtomicInteger stopPixel;

        public permission(int stopPixel) {
            this.stopPixel = new AtomicInteger(stopPixel);
        }
        public int getStopPixel(){
            return stopPixel.get();
        }
    }
}
