# RollStack design

How the screens look and why. The styles live in
`src/main/resources/static/css/app.css`; every value below is a CSS custom
property there.

## Who uses it, and where

| Screen | Person | Device | What matters |
| --- | --- | --- | --- |
| Picker | Order picker in a warehouse | Handheld scanner (360 × 640) or phone, one hand, maybe gloves | The location and how many to take, readable at arm's length; big buttons |
| Manager | Shift lead or planner | Desktop, sometimes a phone | Any container of any round, as planned, step by step |

## Principles

1. **One thing per screen.** First where to take it and how many, then where to
   put it. Rarer actions are in the ⋮ menu. The main action stays at the bottom,
   under the thumb.
2. **Amber means "here".** The quantity to take, the target container, the item to place and the
   current step are the only amber things on a screen. Green confirms, red
   warns, and everything else stays neutral.
3. **Colour is never the only signal.** States also have words ("Marked full",
   "Picked", "max 4 kg on top"), and the 3D colours have a legend.
4. **Works without the 3D view.** Without WebGL or JavaScript, the picker gets
   front and top drawings and the manager gets the stacking-order list. All
   actions are plain forms.
5. **Shows plans, not people.** No screen names or measures a picker.

## Tokens

### Colour

| Token | Value | Use | Contrast |
| --- | --- | --- | --- |
| `--ink` | `#1b2631` | Text, top bar, selected chips | 15.4:1 on white |
| `--muted` | `#4b5a69` | Secondary text | 7.1:1 on white, 6.5:1 on paper |
| `--paper` | `#f3f5f8` | Page background | |
| `--card` | `#ffffff` | Cards, inputs | |
| `--line` | `#d3dae2` | Card borders (decorative) | |
| `--control` | `#7b8a99` | Borders of buttons and inputs | 3.5:1 on white |
| `--quiet` | `#e6eaef` | Badges, closed containers | ink on it 12.7:1 |
| `--primary` | `#0a6b4d` | Main action, links | white on it 6.5:1 |
| `--target` | `#f59e0b` | Fill of the item to place | ink on it 7.2:1 |
| `--target-strong` | `#a85a00` | Border of the target container | 5.1:1 on white |
| `--target-ink` / `--target-tint` | `#8a4a00` / `#fff3d6` | "Put in RC 2" | 6.2:1 |
| `--warn` / `--warn-bg` | `#a3241f` / `#fdeceb` | Errors, "Did not fit" | 6.5:1 |
| `--notice` / `--notice-bg` | `#0a4d38` / `#e3f4ec` | Confirmations, "Picked" | 8.6:1 |
| `--focus` | `#1a56db` | Focus ring (white on the top bar) | 6.2:1 on white |
| `--placed` / `--fragile` | `#9aa5b1` / `#e7a9c0` | Units in the 3D view and drawings | |

Text pairs meet WCAG 2.2 AA (4.5:1). Control borders and focus rings meet
3:1. The amber fill is never used for text or borders on white: it reaches
only 2.1:1 there, so borders use `--target-strong`.

### Type, space and shape

- **Type:** the system font stack, so nothing is downloaded and text renders
  natively on every phone. Body text is 16 px with a line height of 1.45.
  Headings are 1.5 rem (1.75 rem on wide screens) and 1.125 rem. Numbers that
  change use tabular figures.
- **Space:** a 4 px grid, from `--s1` (4 px) to `--s6` (32 px).
- **Shape:** 12 px radius on cards and 8 px on controls. Cards have a faint
  shadow; warnings have none, so they read as flat alerts.
- **Touch:** every control is at least 44 × 44 px (`--tap`). The main picker
  buttons are 60 px high.

## Brand

`static/img/logo.svg` is a roll container (frame and two wheels) holding two
grey cases and one amber one: the product in one picture. It sits on an ink
tile so it works as the favicon and app icon, and it stays readable at
16 px. The wordmark is the name set in the system font, bold.
`static/img/empty-rc.svg` is the same container, empty, for empty states.

## Components

| Component | Class | Notes |
| --- | --- | --- |
| Top bar | `.bar` | Logo, role tag, Picker/Manager switch, skip link |
| Round bar | `.round-bar` | One solid green bar for the whole round, not split by container; back, title, count, ⋮ menu |
| Pick line | `.pick-line` | Location and quantity, 32–56 px |
| Action bar | `.foot` | Sticks to the bottom; the red error strip sits on it |
| Card | `.card`, `.warn-card`, `.empty` | `.empty` centres an illustration, a title and one action |
| Button | `button`, `.button`, `.primary`, `.big`, `.small` | Full width on phones unless `.small` |
| Choice | `.choices` | Radio buttons styled as large tiles |
| Container tab | `.rc`, `.active`, `.closed` | Amber border and tint for the target or selected container |
| Chip | `.chip` | Plan versions; the current one is ink |
| Badge | `.badge`, `.warn`, `.picked` | Short states next to a name |
| Flash | `.flash.error`, `.flash.notice` | After a redirect; announced to screen readers |
| 3D viewer | `.viewer`, `.viewer-tools`, `.legend` | Camera buttons, legend, help text |
| Stepper | `.stepper` | Slider with previous and next buttons; the list follows it |

## Screens and states

| Screen | States |
| --- | --- |
| Picker home | Start form; rounds in progress and completed; **empty**: no rounds yet; invalid input message |
| Take | Location, quantity, scan field; wrong location (red strip); plan changed on another phone; round complete; items that did not fit |
| Place | Container, spots, 3D view; placed all, or fewer |
| Close container | Confirmation, with how many items move; already closed |
| Manager home | Rounds list; **empty**: no rounds yet, with a link to start one |
| Manager round | Versions, container tabs, 3D stepper, stacking order; **empty**: nothing planned for this container; items that did not fit |
| Not found | Unknown round, version or container, with a link back to the right screen |
| Error | Any other failure (Spring's `/error`), with links to both screens |
| No WebGL | Picker: front and top drawings. Manager: the list only |

## Accessibility

- Landmarks: a header and `main` on every page, with a skip link to `main`.
- Visible focus on every control: a 3 px blue ring, white on the dark bar.
- The 3D canvas has a text label, and the same information is always in text:
  where the item goes in words, and the stacking-order list.
- Camera buttons (Front, Side, Top, Reset) work without dragging.
- The stepper works with buttons, the slider's arrow keys, and Enter on a
  list row. Its caption is announced (`aria-live`).
- `prefers-reduced-motion` turns off the camera's easing. Forced-colours
  mode keeps the selected container and step outlined.
- The screens have only been checked with automated contrast figures and in
  Chrome at phone and desktop sizes. They have not been tested with screen
  reader users.
