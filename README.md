# RollStack

RollStack plans how to stack an order into roll containers (RCs) and guides
the order picker through it, item by item.

> Work in progress. The stacking engine, picking rounds stored in PostgreSQL,
> their API, the picker's phone screens, the manager's 3D view and the visual
> design are done. Demo data and screenshots come next.

## Stacking rules

Every plan is checked against these rules:

- Units stay inside the container and never overlap.
- Units stay upright. They may only turn 90 degrees around the vertical axis.
- At least 75% of a unit's base rests on units directly below it.
- No unit carries more than its load limit. A unit passes its own weight and
  everything on it down to the units it stands on, shared by the area it
  rests on each of them.
- A container never exceeds its maximum load.

## How a plan is made

The engine loads containers the way people do by hand:

1. **Columns.** Units are stacked straight up into columns, large cases
   first, so columns narrow upwards. Each unit goes on the column that grows
   least on the floor and fits it most tightly. Units with a load limit, such
   as eggs or bread, come last, so they end up high.
2. **Short columns on top.** A short column is lifted onto another column
   whenever support and load limits allow, so fewer, taller columns need less
   floor.
3. **Floor.** Column footprints are laid out on the container floors with the
   MaxRects method, turning them where that fits better.
4. **Balance.** The columns are then spread over that number of containers so
   each carries a similar weight.

The engine tries several sort orders and floor rules, and keeps the plan that
needs the fewest containers, then the one with the lowest centre of gravity.

**Efficiency.** A test packs 150 random orders of 0.6 to 3 containers of
volume. They need 498 containers, where volume and weight alone would need
366; the first engine, which placed units one at a time, needed 852. The gap
comes from the 75% support rule, load limits and whole case sizes.

The picking sequence follows the plan from the bottom up, so a unit's support
is always in the container before the unit itself.

When the picker marks a container as full, the engine plans again. Units
already in containers stay where they are. Two plans are compared, and the one
that leaves fewer units without a place wins:

- Keep the planned spots in open containers and find room only for the units
  that lost theirs. On a tie this wins, so the picker's plan changes least.
- Plan every unpicked unit anew around the picked ones.

Either way, the remaining units are stacked into columns as for a new plan. Each
column goes to the lowest spot in an open container where every unit in it fits.
Units that fit in no column are then placed one by one. Units that fit nowhere
are reported, never dropped. On 36 test rounds, 242 of 458 units from closed
containers find no place, against 352 when units were placed one by one. Most
of the rest cannot fit: the open containers are already about two-thirds full.

## Assumptions

Container size and limits are configurable and are **assumed values**, not
measured data:

| Setting | Default |
| --- | --- |
| Usable inside size (width x depth x height) | 700 x 600 x 1500 mm |
| Maximum load | 250 kg |
| Minimum support under a unit | 75% of its base |
| Load limits | Eggs, yogurt 4 kg · bread crate 7 kg · tomato crate 10 kg · crisps 1.5 kg · other cases none |

Products come from a synthetic catalogue of 24 grocery cases with invented,
plausible sizes, weights and load limits. Orders are generated from it for
1, 2, 3 or 4 containers. Units are added until no more fit, so the order needs
exactly that many containers and each is about as full as the engine can make
it, around 70% of its volume. The same seed always gives the same order.

## Demo API

```bash
curl 'http://localhost:8080/api/demo-plans?containers=3&seed=7'
```

Returns the order, the load of each container and the stacking steps with
positions in millimetres. `violations` lists broken rules and is empty for a
valid plan.

## Picker screens

Open `/picker` on a phone. The picker chooses 1 to 4 roll containers and
starts a round. For every item the screen shows:

- which container it goes into, with that container highlighted;
- the product, its size and weight, and whether it is fragile or turned;
- where it goes in words, such as "back left, on Water 6 x 1.5 L, at 320 mm";
- a 3D view of the container (Three.js) with the items already in it and the
  new one in orange. Drag to turn, pinch to zoom; an arrow marks the picker's
  side. A switch shows the rest of the container's plan as ghost boxes.
  Without WebGL or JavaScript, a front and a top drawing are shown instead.

**Placed** confirms the item and moves to the next one. **RC 2 is full**
asks for confirmation, closes that container and shows the new plan. Items
that fit in no open container are listed under **Did not fit**. Every action
redirects back to the round, so reloading never confirms an item twice, and
the screens work without JavaScript. If the plan changed on another phone, the
screen says so and shows the new plan.

## Manager screen

Open `/manager` to list recent rounds. A round page shows:

- each plan version of the round, with why it was made, such as "Planned
  again after RC 2 was marked full"; older versions stay viewable;
- a tab per container with its item count, volume filled, load and state;
- the chosen container in 3D, stacked as planned. A slider, or the arrow
  buttons, stacks it item by item with the current item in orange and
  describes where it goes;
- the stacking order as a list, with picked items marked. Clicking a row
  moves the slider to it;
- items that fit in no container in that version.

The screen is read only and works on a phone and a desktop. It shows plans,
not people: rounds store no picker identity and nothing measures pickers.
Container states are the round's current ones, also for older versions.

## Design

[docs/DESIGN.md](docs/DESIGN.md) describes the visual design:

- who uses each screen and on what device;
- the colour, type and spacing tokens, with contrast ratios;
- the components and the states of every screen, including empty, error and
  no-WebGL;
- the accessibility measures.

In short: amber marks the one thing to act on, every control is at least
44 px, and the screens work without the 3D view.

## Picking rounds

A round is one generated order picked into 1 to 4 containers. The picker
follows the plan step by step, bottom-up, and confirms each unit. Steps must
be confirmed in order.

When the picker marks a container as full, it is closed. Units already picked
stay where they are, and the rest are planned again into the open containers.
This makes a new **plan version**. Versions are append-only (the database
rejects changes to them), so a manager can see the plan the picker was shown
at any moment. A pick names the version it was made on: a phone that still
shows an old plan gets a conflict instead of recording a unit in the wrong
place. Units that fit in no open container are listed, never dropped.

A round is completed when every unit with a place is picked. All its
containers are closed then.

Rounds store no picker identity. Orders are synthetic, so every round is
flagged `simulated`.

| Request | What it does |
| --- | --- |
| `POST /api/rounds` `{"containers": 3, "seed": 7}` | Start a round. `seed` is optional. |
| `GET /api/rounds` | Recent rounds, newest first |
| `GET /api/rounds/{id}` | Round with its current plan and the next step |
| `GET /api/rounds/{id}/versions/{version}` | An earlier plan version |
| `POST /api/rounds/{id}/picks` `{"version": 1, "step": 4}` | Confirm a step |
| `POST /api/rounds/{id}/containers/{number}/full` | Mark a container full and plan again |

Errors are [problem details](https://www.rfc-editor.org/rfc/rfc9457) with a
stable `code`, for example `NOT_NEXT_STEP` or `PLAN_CHANGED` (409) and
`ROUND_NOT_FOUND` (404).

## Run locally

Requires JDK 25 and Docker. Maven comes with the project.

```bash
./mvnw spring-boot:test-run
```

This starts a throwaway PostgreSQL in Docker and the app on port 8080. Open
http://localhost:8080/picker. To use
your own database, run `./mvnw spring-boot:run` with `SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` set. Flyway
creates the tables on startup.

## Run on Kubernetes

Requires Docker, [kind](https://kind.sigs.k8s.io/) and kubectl.

```bash
./mvnw test
./k8s/local-up.sh
kubectl --context kind-portfolio -n rollstack port-forward service/rollstack 8081:80
```

Then open http://localhost:8081/picker or http://localhost:8081/manager. The script runs
PostgreSQL as a StatefulSet and generates its password into a Kubernetes
secret, so no password is stored in the repository.

## Tests

```bash
./mvnw test
```

Tests need Docker: the database tests run against PostgreSQL 17 in
[Testcontainers](https://testcontainers.com/), the same version as in
Kubernetes.

`PackingEfficiencyTest` guards the efficiency figures above for new plans and
for planning again, and validates every plan. The engine tests generate orders for 1 to 4 containers with several seeds and
check every plan against the rules. Other tests cover the weight limit,
turning, fragile units, units that do not fit, the bottom-up sequence and
planning again after a container is closed. The round tests cover picking
in order, stale plan versions, marking containers full, units that fit
nowhere, append-only history and two phones picking the same step at once.
The picker screen tests follow a round from start to finish through the
pages, including a reload after a pick and a plan changed on another phone.
`ErrorPageTest` runs a real server and checks that unknown addresses get the
styled error page, not a JSON error. The manager screen tests cover the round list, the scene and stacking order
of a chosen container, older plan versions and unknown rounds, versions and
containers.

## Project layout

```text
src/main/java/dev/rollstack/
  packing/   Stacking engine, plan validator, synthetic catalogue, order generator.
             Plain Java with no Spring imports (a test enforces this).
  round/     Picking rounds, plan versions and picks (PostgreSQL)
  config/    Container settings and Spring wiring
  picker/    Picker phone screens (Thymeleaf)
  manager/   Manager screens: rounds, plan versions, any container in 3D
  view/      Shared by both: 3D scenes, position words, labels
  web/       Demo and rounds API
src/main/resources/db/migration/   Flyway migrations
k8s/         Kubernetes manifests and local-up.sh
```
