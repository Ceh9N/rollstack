# RollStack

RollStack plans how to stack an order into roll containers (RCs) and guides
the order picker through it, stop by stop.

A picker follows the plan on a phone; a manager sees any container of any
round in 3D. Built with Java 25, Spring Boot 4, PostgreSQL and Three.js, and
runs on Docker and Kubernetes. All data is synthetic.

<p>
  <img src="docs/screenshots/picker-take.png" width="230" alt="Picker screen on a handheld scanner: a green bar for the whole round, location D-07 2-1, take 3 fresh tomatoes crates, scan the location to confirm">
  <img src="docs/screenshots/picker-step.png" width="230" alt="Next screen: put 3 in RC 3, middle right, with a 3D view of the container and the three crates in orange">
  <img src="docs/screenshots/manager-phone.png" width="230" alt="Manager screen on a phone: the same green progress bar, plan versions, four container tabs and RC 3 in 3D">
</p>

![Manager screen on a desktop: plan versions, four container tabs, the chosen container in 3D and its stacking order](docs/screenshots/manager-round.png)

## What it does

- **Plans** an order into 1 to 4 roll containers. Every unit rests on at
  least 75% support, stays within the weight limits of what is under it, and
  is picked bottom up.
- **Guides the picker** on a handheld scanner: the location and how many to
  take ("A-23 3-3", "24"), then which container and where in it, in words and
  in 3D.
- **Plans again** when the picker marks a container full. Units already in
  place stay; the rest move to the open containers.
- **Shows the manager** any container of any plan version in 3D, stacked item
  by item.

| Picker: wrong location scanned | Picker: close a container | Picker: round complete |
| --- | --- | --- |
| ![Error strip: scan location D-07 2-1, not 8720000000001](docs/screenshots/picker-scan-error.png) | ![Confirmation: is RC 3 full? 8 items still planned for it will be planned again](docs/screenshots/picker-close-rc.png) | ![Round complete: 59 items picked into 2 containers](docs/screenshots/picker-done.png) |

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
4. **Balance.** The columns are spread over that number of containers, each to
   the least loaded one where it fits. Then columns are moved from the heaviest
   container, or swapped for lighter ones that fit their spot, while that
   narrows the gap between the heaviest and lightest container.
5. **Top-up.** Units that found no column spot are placed one by one. A unit may
   rest on several columns whose tops are level, which no single column offers.
   Then the emptiest container is emptied into the others if it can be. If a
   plan uses more containers than it has to, one fewer is tried.

The engine tries several sort orders and floor rules. It keeps the plan that
needs the fewest containers, then the one with the most even loads (in 20 kg
bands), then the one with the lowest centre of gravity.

**Efficiency.** A test packs 150 random orders of 0.6 to 3 containers of
volume. They need 488 containers, where volume and weight alone would need
366; the first engine, which placed units one at a time, needed 852. Most of
the gap is narrow space beside columns whose upper cases are smaller than the
lowest one, and floor the column footprints do not cover. Relaxing the support
rule to 50% or lifting every load limit changes the fill by about one point.

**Balance.** On 60 random orders of 2 to 4 containers, the heaviest container
carries 33 kg more than the lightest on average, against 69 kg before columns
were moved and swapped.

The picking sequence brings units of one product together, so the picker takes
several at a location. Within a container, a unit always comes after everything
below it, and after units behind it that start at the same height or lower. On
20 test orders, 1460 units take 636 stops, against 1389 when picked layer by
layer. The sequence does not shorten the walk between locations.

When the picker marks a container as full, the engine plans again. Units
already in containers stay where they are. Two plans are compared, and the one
that leaves fewer units without a place wins:

- Keep the planned spots in open containers and find room only for the units
  that lost theirs. On a tie this wins, so the picker's plan changes least.
- Plan every unpicked unit anew around the picked ones.

Either way, the remaining units are stacked into columns as for a new plan. Each
column goes to the lowest spot in an open container where every unit in it fits.
Units that fit in no column are then placed one by one. Units that fit nowhere
are reported, never dropped. On 36 test rounds, 264 of 466 units from closed
containers find no place. When units were placed one by one, 352 of 458 found
none, on the first plans of that time. Most of the rest cannot fit: the open
containers are already about two-thirds full.

## Assumptions

Container size and limits are configurable and are **assumed values**, not
measured data:

| Setting | Default |
| --- | --- |
| Usable inside size (width x depth x height) | 700 x 600 x 1500 mm |
| Maximum load | 250 kg |
| Minimum support under a unit | 75% of its base |
| Load limits | Eggs, yogurt 4 kg · bread crate 7 kg · tomato crate 10 kg · crisps 1.5 kg · other cases none |

Storage locations are invented too. "A-23 3-3" is aisle A, bay 23, shelf 3,
place 3. Each product has one location with unlimited stock.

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

Made for a handheld scanner with a small screen (360 x 640), and usable on any
phone. Open `/picker`, choose 1 to 4 roll containers and start a round. A solid
green bar at the top shows progress through the whole round. Each stop has two
screens:

1. **Take.** The location and how many to take, in the largest type, then the
   product. Scan the location to go on. A wrong code shows a red strip, such as
   "Scan location A-23 3-3, not 8720000000001". Scanners that type like a
   keyboard and end with Enter work without setup. **Confirm without scanning**
   does the same by hand.
2. **Place.** The container, the spots in words, and a 3D view (Three.js) with
   the new items in orange. Drag to turn, pinch to zoom; an arrow marks the
   picker's side. A switch shows the rest of the plan as ghost boxes. Without
   WebGL or JavaScript, a front and a top drawing are shown instead.

**Placed 3** confirms all of them. **Placed fewer?** confirms some, and the rest
stay on the screen without a new scan. **RC 2 full** asks for confirmation,
closes that container and shows the new plan; the ⋮ menu does the same for the
other containers. Items that fit in no open container are listed under **Did
not fit**. Reloading never confirms an item twice, and the screens work without
JavaScript. If the plan changed on another phone, the screen says so.

## Manager screen

Open `/manager` to list recent rounds. A round page shows:

- each plan version of the round, with why it was made, such as "Planned
  again after RC 2 was marked full"; older versions stay viewable;
- the same green progress bar as the picker's, for the chosen plan version;
- a tab per container with its item count, volume filled, load and state;
- the chosen container in 3D, stacked as planned. A slider, or the arrow
  buttons, stacks it item by item with the current item in orange and
  describes where it goes;
- the stacking order as a list, with locations and picked items marked. Clicking a row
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

## Demo data

With `rollstack.demo.enabled=true`, the app creates four rounds on startup
if the database has no rounds yet. A database that has rounds is never
changed. The rounds use fixed seeds, so they are the same on every install:

| Order | State |
| --- | --- |
| ORD-2RC-7 | Completed |
| ORD-4RC-56205 | 45 items picked; RC 2 marked full and planned again (plan v2) |
| ORD-3RC-42 | A third picked |
| ORD-1RC-3 | Just started |

The Kubernetes deployment turns this on. Like every round, the demo rounds
are flagged simulated. The screenshots in `docs/screenshots` show these
rounds. A manager link can open the stepper at an item, for example
`/manager/rounds/2?rc=1&step=24`.

## Known limits

- Container sizes, weight limits and load limits are assumptions (see
  above), not measured data.
- A container is filled to about 73% of its volume. The loss is mostly narrow
  space beside columns whose upper cases are smaller than the lowest one, and
  floor left between column footprints. Going much further needs a different
  method than columns.
- Loads are even only when there is room to move columns. Full containers leave
  little: in the first plan of the demo round ORD-4RC-56205, RC 4 carries
  185 kg and RC 2 51 kg.
- The scan flow was tested with typed codes, not with a real scanner.
- Planning again after a container is closed fits fewer units than a fresh
  plan, because units already in place cannot move.

## Picking rounds

A round is one generated order picked into 1 to 4 containers. The picker
follows the plan in order and confirms the units of each stop, all at once or in
parts.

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
http://localhost:8080/picker. To start with demo rounds:

```bash
./mvnw spring-boot:test-run -Dspring-boot.run.arguments=--rollstack.demo.enabled=true
```

To use your own database, run `./mvnw spring-boot:run` with `SPRING_DATASOURCE_URL`,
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
`PickSequenceTest` checks that every unit stays reachable and counts the stops.
The picker screen tests cover scanning, placing part of a take, and follow a round from start to finish through the
pages, including a reload after a pick and a plan changed on another phone.
`DemoRoundsTest` checks the demo rounds and that a database with rounds is
left alone. `ErrorPageTest` runs a real server and checks that unknown addresses get the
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
  stock/     Storage locations of the synthetic products
  demo/      Demo rounds for an empty database
  web/       Demo and rounds API
src/main/resources/db/migration/   Flyway migrations
k8s/         Kubernetes manifests and local-up.sh
docs/        Design notes and screenshots
```
