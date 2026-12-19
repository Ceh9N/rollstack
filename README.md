# RollStack

RollStack plans how to stack an order into roll containers (RCs) and guides
the order picker through it, item by item.

> Work in progress. This first phase contains the stacking engine and a demo
> API. The picker's phone view and the manager's 3D view come next.

## Stacking rules

The engine places each unit at the lowest valid spot and checks every plan
against these rules:

- Units stay inside the container and never overlap.
- Units stay upright. They may only turn 90 degrees around the vertical axis.
- At least 75% of a unit's base rests on units directly below it.
- Nothing is stacked on a fragile unit.
- A container never exceeds its maximum load.
- Heavy units go first, so they end up low. When an order needs several
  containers, heavy units are spread over the floor of each one instead of
  being stacked high in the first.

The picking sequence follows the plan from the bottom up, so a unit's support
is always in the container before the unit itself.

When the picker marks a container as full, the engine can plan the units that
were meant for it again: units already in containers stay where they are, and
the rest go to containers that are still open. Units that fit nowhere are
reported, never dropped.

## Assumptions

Container size and limits are configurable and are **assumed values**, not
measured data:

| Setting | Default |
| --- | --- |
| Usable inside size (width x depth x height) | 700 x 600 x 1500 mm |
| Maximum load | 250 kg |
| Minimum support under a unit | 75% of its base |

Products come from a synthetic catalogue of 24 grocery cases with invented,
plausible sizes and weights. Orders are generated from it so that they need
exactly 1, 2, 3 or 4 containers. The same seed always gives the same order.

## Demo API

```bash
curl 'http://localhost:8080/api/demo-plans?containers=3&seed=7'
```

Returns the order, the load of each container and the stacking steps with
positions in millimetres. `violations` lists broken rules and is empty for a
valid plan.

## Run locally

Requires JDK 25. Maven comes with the project.

```bash
./mvnw spring-boot:run
```

## Run on Kubernetes

Requires Docker, [kind](https://kind.sigs.k8s.io/) and kubectl.

```bash
./mvnw test
./k8s/local-up.sh
kubectl --context kind-portfolio -n rollstack port-forward service/rollstack 8081:80
```

Then open http://localhost:8081/api/demo-plans?containers=2.

## Tests

```bash
./mvnw test
```

The engine tests generate orders for 1 to 4 containers with several seeds and
check every plan against the rules. Other tests cover the weight limit,
turning, fragile units, units that do not fit, the bottom-up sequence and
planning again after a container is closed.

## Project layout

```text
src/main/java/dev/rollstack/
  packing/   Stacking engine, plan validator, synthetic catalogue, order generator.
             Plain Java with no Spring imports (a test enforces this).
  config/    Container settings and Spring wiring
  web/       Demo API
k8s/         Kubernetes manifests and local-up.sh
```
