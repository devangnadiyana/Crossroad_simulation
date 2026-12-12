# Thread Safe Crossroad Traffic Simulation - University Project

[![tests](https://github.com/devangnadiyana/Crossroad_simulation/actions/workflows/ci.yml/badge.svg)](https://github.com/devangnadiyana/Crossroad_simulation/actions/workflows/ci.yml)

A Java Swing traffic simulation where every car is its own thread. Cars were colliding in the middle of the crossroad and jumping queues, and I traced and fixed the race conditions behind it. Then I made the fixes testable. Solo coursework for my MSc in Computer Science at Newcastle University, 2026.

The simulation started from **Bakir Yagoub's open-source Java Crossroad Simulation** (MIT licence, 2023, see [LICENSE](LICENSE)): the window, the car animation and the traffic-light cycle are his work. The thread safety described below is mine.

![The simulation running: road 1 has green and its cars cross, road 2's cars wait at the red light](docs/screenshot.png)

## The problem

Two roads, four lanes each. A light manager thread switches the lights every few seconds. Every car is a thread that drives to the stop line, waits for green and crosses. In the starting code:

* **Cars from both roads met in the middle.** A car checked that its light was green, released the lock, then took it again to count itself into the intersection. If the lights changed in that gap, the light manager saw an empty intersection and gave the other road green while the first car was already driving in. This is a check-then-act race.
* **Waits could let a thread through early.** The light manager waited for the intersection to empty inside an `if` instead of a `while`, so after a spurious wake-up or a stale signal it carried on without checking again.
* **Cars overlapped in a lane and stopped short of the line.** Each car worked out its own stopping point from shared arrays, and lanes were picked at random.

```mermaid
sequenceDiagram
    participant A as Road 1 car
    participant L as Light manager
    participant B as Road 2 car
    Note over A,B: Before: the check and the count are separate steps
    A->>A: lock, light is green, unlock
    L->>L: lock, no cars counted, road 2 green, unlock
    B->>B: lock, light is green, count = 1, unlock
    A->>A: lock, count = 2, unlock
    Note over A,B: a car from each road in the middle: collision
```

## What I changed

* **The intersection** ([`IntersectionGate`](src/main/java/mini/projet_dac/IntersectionGate.java)). One lock guards the light state and the number of cars in the middle. A car checks for green and counts itself in as one step. Changing the lights turns both roads red and waits until the last car has left before the other road turns green. Every wait re-checks its condition in a `while` loop.
* **The lanes** ([`LaneDequeueLogic`](src/main/java/mini/projet_dac/LaneDequeueLogic.java)). Each lane is a queue behind a fair `ReentrantLock`, so cars get in in the order they arrive. A car arriving at a full lane (five cars) waits on a `Condition` instead of spinning. Each car holds a permission with an `AtomicInteger` stop position: the first car stops at the line, the next 80 pixels behind, and so on. When the front car drives off, everyone behind moves up one place.
* **Load balancing.** New cars go to the lane with the fewest cars instead of a random one, with a minimum gap between cars entering the same lane.

```mermaid
sequenceDiagram
    participant A as Road 1 car
    participant G as IntersectionGate
    participant L as Light manager
    participant B as Road 2 car
    Note over A,B: After: one atomic step, and the lights wait for the middle to clear
    A->>G: enter(ROAD_1): green, so count = 1
    L->>G: switchLights(): both red, waits while count > 0
    B->>G: enter(ROAD_2): red, waits
    A->>G: exit(): count = 0
    G-->>L: middle is clear, road 2 turns green
    G-->>B: enters
```

## Tests

```bash
./mvnw test
```

14 JUnit 5 tests on the concurrency code. None of them needs a screen.

* **Stress test, lanes:** 3,000 cars from 12 threads go through one lane as fast as they can. It fails if two cars are ever at the stop line together, a lane holds more than five cars, a car is given a stop position between places, or the run deadlocks.
* **Stress test, intersection:** 16 car threads make 4,000 crossings while the lights change as fast as possible. Each car checks that no car from the other road is inside with it.
* **The original race, reproduced:** latches force the interleaving shown above against a copy of the old logic, and two cars end up in the middle. The same sequence against `IntersectionGate` cannot happen, because the light change waits for the car.
* Behaviour tests: red means wait, the lights wait for the middle to clear, a full lane holds new cars until one leaves, waiting cars get in first come first served, and the least busy lane is chosen.

The tests also pass with the JVM pinned to a single CPU core. GitHub Actions runs them on every push.

## Run it

You need Java 21.

```bash
./mvnw package
java -jar target/crossroad.jar
```

Press START. The sliders set the car speed, how often a new wave of cars arrives, how long each light lasts and how many cars come in each wave. STOP pauses everything, and START carries on.

## Where things are

Class names are in French, as in the original project: *voiture* is car, *voie* is lane, *carrefour* is crossroad and *feu* is traffic light.

| Class | What it does | Whose |
|-------|--------------|-------|
| `IntersectionGate` | Light state and cars in the middle, under one lock | mine, taken out of `carrefourManager` |
| `LaneDequeueLogic` | Lane queues and stop positions | mine |
| `carrefourManager` | Moves the cars and updates the light icons, using the gate | original, reworked |
| `MiniProjet_DAC` | The window, the settings and the thread that creates cars | original, with my lane choice |
| `voitureV1_V2`, `voitureV2_V1` | A car thread on road 1 or road 2 | original |
| `lightManager` | The thread that changes the lights | original |

## Known limitations

* Car positions and light icons are updated straight from the car and light threads, as in the original, rather than on the Swing event thread.
* The window has a fixed size and the road geometry is in pixels.

## History

* **2023:** Bakir Yagoub wrote the original simulation (MIT licence).
* **2026, coursework:** I found and fixed the races: the intersection check, the `while` loops, lane control with stop positions, and least-busy lane choice.
* **After submission:** Maven build, images loaded from the classpath (road 1's lights pointed at files that never existed, so they never showed), the intersection rules moved into `IntersectionGate`, dead code removed, tests and CI.

## Licence

MIT, see [LICENSE](LICENSE). The original copyright is Bakir Yagoub's, and my changes are under the same licence.
