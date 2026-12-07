# Rebuild native design

A lifter uses the phone under bright gym lighting, then in a dim room at home:
respect system light/dark mode rather than imposing either.

## Design system ("Ink + Ember")

Everything visual comes from `ui/theme/Theme.kt` and the shared components in
`ui/Components.kt`; screens never pick their own sizes or colors.

- **Color.** A warm tinted canvas with lighter (light) or raised (dark) cards,
  separated by tone, never by borders or dividers. Light: canvas `#F3EFE9`, cards
  `#FFFFFF`. Dark: canvas `#0F0E0D`, cards `#1D1B19`. Signal amber `#FFB224`
  (`SignalAmber`) with ink labels (`#231500`) is the one action and alert color in both
  themes: main buttons, the rest progress rail, the ringing alarm and Up next takeover,
  selection and today's progress. On dark, the large fills (`primaryContainer`: main
  buttons, the Up next sheet, the alarm bar) soften to `#EBA42A`, where full-strength
  amber glared against the near-black canvas. Small markers (calendar days, the current exercise's badge, chart
  bars) stay `#FFB224`, and amber as text, lines and chart marks (`accentText()`:
  ledger values, chart lines and readouts, quiet text buttons, rings) stays full
  `#FFB224` on dark and is amber-ink `#6B4E0E` on light. Focus rings and selected
  controls use `primary`: amber-ink `#7A4D00` on light and `#FFB94A` on dark. Selection is
  `secondaryContainer` everywhere (chips, tabs, segmented controls). `ThemeTest`
  holds every text and control pair at WCAG 4.5:1 (3:1 for outlines) in both themes.
- **Type.** The app ships its own fonts, so a maker's or user's system font never
  mixes with its design: Archivo (width 100, 400–700) for words, and Archivo at
  width 80, Bold for the numbers a lifter reads at a glance (countdown, set
  values, entry tiles, stat tiles, chart readouts); every role uses tabular
  figures. `scripts/fonts/build_archivo.py` builds them with Roboto's vertical
  metrics, `↳ ● ○`, and a wider space in the numerals; the choice is in
  `design-council/app-fonts/decision.md`. Top-level screens name
  themselves in `headlineLarge` (32 sp, tight tracking); exercise and session names
  are `headlineMedium`. Logged sets use `ledgerValueStyle()`.
- **Shape.** Buttons are full pills; chips, fields, tiles and exercise tabs 12 dp;
  cards, grouped lists, and floating instrument bars (rest, stopwatch, alarm) 20 dp
  (4 dp where grouped rows meet, with 2 dp gaps); docks 24–28 dp top corners; dialogs 32 dp.
- **Buttons.** Main actions are signal-amber pills (`Button`). Secondary actions
  are tonal pills (`SecondaryButton`). Destructive actions are red. In dialogs the
  confirm action is an amber (or red) pill and dismiss is a tonal pill; plain text
  buttons appear only outside dialogs for quiet links. A destructive action inside a
  dialog that opens its own confirmation (Remove from plan, Delete set) is an
  outlined pill with red text and a red edge; only the final confirm is filled red.
  Selection pills (chips, tabs, unit and range choices) show no press flash: the
  selected fill is the feedback.
- **Choices and editors.** A single choice is a grouped list of tonal rows
  (`RadioRow`): the chosen row fills amber-tinted, bolds and takes a check, never a
  bare radio button. A setting with fixed values is a row with its value in the
  accent and a chevron (`EnumChoice`); a duration is a row or filled field that opens
  the wheels. Counts use `Counter`: one quiet outlined capsule, − value +, with
  light glyphs and the value at row text size; no amber, which stays for chosen rows
  and accent values. It is drawn 40 dp tall; each segment still takes a 48 dp touch. Ways to reach something else (All exercises, New exercise) are rows
  of their own group, not loose pills. Expanding options open as rows of the same
  group, and a saved note is a block inside it; nothing expands onto the bare page.
  Above 130% text, values move under their labels rather than squeezing them.
- **Every exercise names its muscle and equipment.** There is no "Unspecified" choice. A new exercise's rows read a muted "Choose"; Add with one missing turns it red, names it under the rows and scrolls there. Bodyweight loading fills Bodyweight equipment and Cardio fills Full body; from a plan slot the muscle starts as the slot's. Older custom exercises without them show "needs a muscle" in the library, behind one quiet "Show" row, never a prompt mid-workout.
- **Spacing.** A 4/8/12/16/20/24 dp grid; a 20 dp gutter; 16 dp between sections.
  Content is a centered column capped at 640 dp on wide windows. Scrolling pages
  fade at an edge only when there is content beyond it.
- **Headers.** A screen's header gives its room to the page as the page scrolls,
  1:1 with the finger, and opens again only once the page is back at its top. A
  top-level title shrinks into a compact row that hugs it (titleLarge size) and
  the subtitle folds away under it; a pushed screen keeps Back, its title and its
  actions in a 48 dp row and folds only its subtitle. At large text the actions'
  own row moves up beside the compact title when they fit. A finger lifted part
  way settles it with `Motion.settle()`, the way it was heading. The workout keeps
  its header still. The header is frosted glass: the page beneath it blurred
  (Android 12+) under the page colour at 91%. Once the page has scrolled under it,
  the frosted pane fades out over 24 dp below the header's edge (40 dp at large
  text), so rows go from blurred to sharp gradually and the title keeps a calm band
  beneath it. The scrolling body that sits first under it passes beneath
  (it pads itself by the header's height, so at rest nothing moves); a body with
  fixed controls above it, like History's tabs, stays below them. Under the glass
  that feathered edge replaces the page's top fade. Grey text never sits on the
  glass: the subtitle is gone before anything scrolls under it.
- **Motion.** Only state changes move. State changes take 150–220 ms; navigation
  and sheets up to 300 ms (a chart's line drawing in, 600 ms, is the one longer rule), readable by 150 ms; exits are faster than entrances.
  Travel that comes with a fade stays visible; sideways means sequence, counts
  roll in the direction they change. Motion that follows a finger is instant.
  Every value comes from `ui/theme/Motion.kt`. Android's animation scale,
  including Remove animations, applies to animation; thresholds that carry
  information (a slow save, a slow load) are real time. No frame is ever blank,
  and no change is shown half made: a transition starts from its first drawn
  frame, and the kinds of drawing transitions need are drawn once, unseen, while
  the app is idle after launch.
- **Haptics.** A confirm tick as a saved set first shows and as a workout's
  receipt lands; a long-press tick as Up next covers the screen and as a held
  exercise pill lifts, and a light tick each time it passes another. Motion never
  delays a tick.
- **Navigation.** Compact floating capsule bottom navigation bar on phones (aligned
  to the 20 dp card gutter above the gesture area, sliding a compact warm-amber pill
  behind the active icon and label, with direct-manipulation touch-and-drag scrubbing
  across tabs where the pill blooms immediately on touch-down, swells mid-flight on
  direct taps, stretches horizontally while subtly thinning vertically at speed, gently
  magnifies the hovered icon and label beneath it, and contracts back down as it
  settles onto the newly highlighted tab, with discrete haptic ticks on tab boundaries
  and release-to-commit); a compact navigation rail at 600 dp and wider.
  Predictive Back is enabled. Bottom navigation rides above the keyboard, the
  workout dock paints behind the gesture area in its own color, and shared rest
  and stopwatch bars float consistently as 20 dp instrument cards aligned to the
  20 dp grid across both the workout and tab screens (the active rest card glows in
  warm `secondaryContainer` ember wash — sunlit amber-cream in light, ember-bronze in
  dark — separating cleanly by tone with zero drop shadow, 8 dp above the nav capsule,
  with large condensed numerals, a 4 dp pill-capped ember progress rail clear of the
  20 dp corners, and two unmistakable tactile pill buttons: lifted tonal `+30 s` and
  deep-ink `Skip` so Log set and Resume workout stay the sole signal-amber
  CTAs; skipping cools the card to neutral paper/charcoal while the ringing alarm and Up
  next takeover ignite it to full `primaryContainer` amber). Scrolling pages glide behind
  the floating bottom chrome under the same frosted glass pane as the top header
  (2 dp blur on Android 12+ under the page color at 91% uniformly across and beneath
  the floating pills, with a 20 dp feathered top edge, 28 dp at large text, scaling
  continuously to zero at scroll end). The four tabs are built once, warmed
  in the background after launch, and kept: switching tabs shows an
  already-built screen with its scroll position and sub-tab, fading in over
  the one it replaces (which stays whole beneath it until covered). Pushed screens come in from the right and leave the way
  they came; Back's gesture previews the screen beneath, except where Back asks
  first. Hidden tabs are absent from the semantics tree and Back, and
  don't recompose while another screen changes the data. Pushed screens
  (workout, details, editors) still start fresh each time they're opened. See
  `docs/performance.md`.
- **Dialogs.** One `AdaptiveDialog`: scrolling body, actions in Material order
  (dismiss, then confirm) that wrap only when they don't fit, and Back that closes
  the keyboard before the dialog.

Finishing a workout ends on a **receipt** sheet: "Push saved", the date and time
range, one line of working sets, exercises and minutes, then each exercise's best
normal working set with any real gain over the last comparable session ("+2.5 kg
vs last time", "+2 reps"). A lighter day shows as it was, never as a loss. It
states whether the workout counts for its week, and offers View workout and Done.
No score, streak or celebration beyond a confirming tick.

Before the first working set, the dock's single left toggle chip is Warm-up; once
a loaded working set can take a drop, that chip becomes Drop (and Warm-up moves
into the quiet Type menu) so adding a drop mid-exercise — for example on set 2 of
3 — is one tap, and tapping Drop again is its own exit. In drop mode the ledger's
highlight band glides up to the targeted set and expands a quiet `↳ Drop —`
placeholder, while the load field shows "from N" (or prefills last time's matching
drop). Logging a drop restarts the set's rest and returns immediately to the next
set (or Target done) so a lifter is never stuck in drop mode after resting. After
the target is met, Next (or Finish workout) is the one full-width action; "Add
drop" and "Extra set" sit quietly beneath it. Next reads "Next: *name*" on one
centred line whenever it fits; only a name too long for that becomes a quieter
"Next" over the centred name. Either way it is read as "Next: *name*".

A drop is part of its set, never a set of its own and never a relabelling of it.
Set 2 keeps reading as set 2 everywhere (the ledger, a finished workout, an
exercise's history): its own load × reps and RIR, its pencil, then each drop
beneath it as "↳ Drop 32.5 × 7" with its RIR, the unit implied by the set above.
Rest-pause stages read the same way as "↳ Pause". Last time shows an earlier
set with drops the same way, muted. Charts, records, prefill and the receipt's
best set read a drop set by its own first stage; drops are never plotted. The
set's editor lists "Set", then "↳ Drop 1", "↳ Drop 2", and offers "Add a drop";
structural repairs (Move into set N, Change type, Delete) live in the title's ⋮
menu on both SetEditDialog and GroupDialog. Spoken: "Set 2: 42.5 kg per dumbbell
× 9 @ 1 RIR, with 1 drop: 32.5 kg per dumbbell × 7 @ 0 RIR."

The rest bar is a floating 20 dp warm ember instrument deck (`secondaryContainer`:
sunlit amber-cream in light mode, ember-bronze in dark mode, aligned to the 20 dp
card gutter and capped at 640 dp on wide windows, separating purely by tone with
zero drop shadow across both the workout and tab screens): an accent "Rest" label
over a large 40 sp condensed countdown, two tactile pill buttons (lifted tonal "+30 s"
keycap and deep-ink "Skip") plus Options, with a 4 dp inset
pill-capped ember progress rail clear of the 20 dp corners. Skipping a rest with
more than five seconds left cools the card to neutral paper/charcoal in the exact
same height for four seconds (longer if TalkBack asks for it), showing a calm
"Skipped" title where the countdown was, Undo where Skip was, and a quiet dismiss
icon in Options' slot; Undo brings back the same deadline, then the bar collapses
as usual. −30 s and Set time (minute and second wheels) live in Options.
Leaving the app during a rest shows a picture-in-picture countdown and an ongoing
countdown notification. At text above 130% or in a short landscape window (under
480 dp tall, keyboard or not) the bar folds into one line ("Rest 2:30 · alerts off")
so it never takes the workspace; the time stays whole and the note is cut first.

**Units.** Each exercise records in kg, lb, or plates per stack where the plan
defines a stack; More › Units sets the default for new and unpinned exercises.
A set keeps the unit it was entered in and is never converted. Comparisons
(Last time, records, receipt gains) only pair sets of the same unit, and screen
readers hear "pounds", not "lb".

**Body.** Weigh-ins and weekly circumference checks live under History › Body and
on Today beneath the week. The approach copies what the research
(`docs/research/progress-tracking.md`) found most trustworthy across MacroFactor,
Happy Scale, Libra, Strong and Hevy:

- *Weight.* Each reading is a hollow dot; the weekly average (the mean of each
  day's mean, so two weigh-ins on one day count once) is a solid amber line that
  breaks across a missing week instead of drawing through it. Each average sits
  on the mean day of its weigh-ins, never in days still to come. The summary
  card leads with this week's average once it has three weigh-ins, and until
  then with last week's, with "So far this week" beneath; the change over four
  weeks is shown only when both weeks have readings. Ranges 1M/3M/6M/1Y/All. Neutral signs: a change is
  "−0.8 kg", never green or red.
- *Measurements.* One weekly form for the chosen sites (waist at the navel by
  default; the WHO midpoint is a separate site, so the two are never mixed), each
  with its landmark and last value. Every site has its own chart and list, with
  change since last and since first written out on each row. A gap of more than
  a missed week breaks a site's line. No body-fat estimate is derived.
- Every chart names its unit, labels its start, middle and end dates
  ("d MMM yyyy"), and has a text equivalent directly beneath it and one spoken
  summary. Values keep their unit and dates their month on one line
  (non-breaking spaces), so 200% text never splits "82.3 kg".
- Every chart can be touched. A press or a horizontal drag selects the nearest
  point (a session on exercise charts), marks it with a guide line and a ring,
  and gives a light tick as the selection moves. A readout above the chart
  names it: "83.7 kg average · Mon 31 Aug – Sun 6 Sep · 3 days", or
  "27.5 kg/DB × 2 · 15 Sep 2026 · 2 sets". Until the first touch it shows the
  latest point and a small "Touch to read" beside the value, so the line under
  them has the card's full width (two lines at large text). The readout keeps
  its height, so touching never moves the chart, and vertical drags still scroll the page.
  Screen readers use the chart like a slider: swiping up or down steps through
  the points and reads each one.
- Every line chart draws itself in: its line, wash, points, ring and rep labels
  are revealed left to right over 600 ms (Draw in) once at least half of it is
  on screen, and again when its data or range changes. Gridlines, axes, readout
  and touch are there from the first frame, and a touch shows the chart whole.
  A kept tab, a History page off to the side or a card below the fold waits
  until it is seen; once started it runs to the end. It plays once per data: a
  chart scrolled away and back, or rotated, is already drawn. With Remove
  animations the chart is whole from its first frame.

**History** opens on a month calendar of finished workouts (a filled day opens
the workout; today is a neutral outline, so it never reads as a workout) and
working sets per primary muscle, starting on the latest week that has any, then
the list. Tabs never break a word: at large text they scroll. The tabs are pages: swipe left or right between
them, and the indicator slides with the finger. A horizontal drag on a chart reads the chart instead, so charts
keep their touch.
The calendar, the muscle bars and every chart sit in cards; workouts, exercises,
records and sessions are grouped lists. Set charts draw each session's best set as
a straight amber line over a soft fill (other sets are faint dots, the latest point
is ringed); the bodyweight average is a smooth curve. A finished workout opens on
Minutes, Working sets and Exercises tiles (stacked full width above 130% font
scale, like Plan's weekly totals), then one card per exercise.
Exercises have a search field; each exercise's page adds **Records**: the
heaviest working set actually lifted at each rep count up to 15, with ones beaten
at more reps folded away. No estimated one-rep max.

The rest of this document records how each feature's surfaces were decided.

Workout is the primary destination, organized since 0.1.6 as a set-first logbook.
Numbered exercise pills (order badge, name, working-set count; a check once the
target is logged) sit above one focused exercise, headed by two lines only: its name,
with the unit chip baseline-aligned at the end of the name's first line, then one quiet
line "Target: 2 sets · 8–12 reps · 3 RIR". How the load is entered leads that line only
when the chip can't say it ("Per dumbbell · Optional goal: 3 sets", "Bodyweight · no weight
recorded · …"); a plain kg or lb load adds nothing, and the unit dialog explains that
a total load includes the bar. The set ledger follows, one row per working-set ordinal
with Set, **Last time** and **Today** columns. The working-set count lives in the
Today header ("Today **0 of 2**", the count a step larger, accent once the target is
met), not on a line of its own; it is spoken whole, with any set in progress and
warm-ups. Last time holds same-unit working sets from
the dated last comparable workout, paired in the order the entry prefill already
uses. Today holds the saved set with its own unit, RIR and a correction action,
or a dashed, explicitly labeled placeholder (Up next / Not logged), never a
projected value. Warm-ups are separate W rows outside pairing and counts; a set in
another unit has no comparison; extras beyond the target are labeled.
Secondary actions (next exercise, Target details with baseline, advisory upper,
today's adjustment and rest, exercise note) form one aligned list under the
ledger; target details remain distinct from today's chosen target.
After the target is met, Next is primary and logging an extra set is explicit
but unrestricted. Rest remains visible without preventing logging. History, plan,
backup and concise help are secondary. Use open lists and dividers instead of
nested cards. Destructive replacement/discard requires explicit confirmation.

The next set's entry (warm-up toggle, labeled numeric fields, Log) is pinned in a
bottom dock on roomy portrait windows: window height at least 600 dp and font
scale at most 130%. The dock is capped at 60% of the height so the ledger stays
visible, and scrolls itself if its content is ever taller. At larger text, in
landscape or in short windows the same entry moves inline into the scrolling
workspace rather than consuming the viewport. Placement follows the window, never
the keyboard, so focusing a field cannot move it; the dock takes the full height
only while its own field has the keyboard. Both placements share one draft, so
typed values, the stable draft key and the stale-draft guard survive the move.

Drop and rest-pause sets (0.1.7) live inside the same entry, not a separate mode.
A quiet set-type control sits at the end of the entry's context line (Normal,
Drop set, Rest-pause, each explained in one menu line). Normal keeps the prefilled
one-tap Log. A chosen type relabels the one primary action: Log stage 1, then Add
drop or Add mini-set. An outlined Finish set sits beside it, and rest-pause adds
a text-style Start 20 s pause. In the ledger, a drop or rest-pause set is one
numbered row with its method and stacked stages. An open set has an accent outline
and "in progress", and isn't counted until finished. Its spoken label is one set
with numbered stages. Tapping a set opens one dialog for stage corrections, a
missed stage, its type, Finish set and deletion. Another exercise's entry is
replaced by a short notice with Go to and Finish that set, so new sets never
interleave with an open one. No new palette roles, icons or panels.

Flexible workouts (0.1.8) reuse these surfaces rather than adding a builder. The
exercise pills end with an outlined Add exercise pill, and More workout actions
holds Add exercise and Reorder exercises. An added exercise's pill, spoken label
and target line say it is optional ("Added today · optional, no target", or its
optional goal). Its options list holds Goal and rest, Save to *routine* plan… and
Remove from this workout. A planned exercise below target adds Skip today · target
stays. A skipped exercise's entry becomes a short panel that keeps its target in
words, with Next (or Finish workout) and Undo skip side by side at one height. When
"Next: *name*" won't fit on one line there, or at large text, Next takes its own
full-width row above Undo skip. Reorder
is a dialog of rows with labeled 48 dp Move up and Move down icon buttons, for
this workout only. An extra workout opens on one clear action, Add your first
exercise, and its header says it is outside the plan. Its Finish dialog asks for
one logged set (a warm-up is enough) and offers Discard only while it is empty. Removing an added exercise
that holds records uses the destructive confirmation, naming what is deleted.
Plan lists the user's own exercises among the numbered slots, and removed
originals sit in a quiet "Removed from future … workouts" list with Restore. No
new palette roles; three Lucide icons (arrow-up, arrow-down, undo-2) are added.

Reusable routines (0.1.9) add one deliberately plain builder rather than a new
mode. **Your routines** (from Today, Plan and More) is an open list: name, then
exercise and working-set counts, then where its copies are scheduled, by phase.
A routine opens on its primary Start (Start as extra session, or Start *name* when
this phase's week has copies), with one line saying how it will count. Add to a
weekly plan, Edit routine and Delete follow, then its numbered exercises and an
"On weekly plans" list that offers Update only where a copy differs. The editor
is shared by New routine, Edit, Save as routine from History and a copy's Edit:
a name field, numbered exercise rows with their targets, labeled 48 dp Move up,
Move down and Remove icon buttons (stacked below the row above 130% font scale),
an inline Undo line after Remove, and Add exercise from the same library picker.
A row missing targets, listed twice or counting reps differently from the plan
says so in error text on the row itself; Save names the first problem and
scrolls to it. Leaving with changes asks before discarding.

Choosing is never guessed. Starting a routine whose copies are on this week opens
radio rows, one per copy (its day, with "2 of 2" for same-named twins, and this
week's status) plus Extra session, with nothing preselected. Scheduling picks a
phase (from the library only) and a day; each day row names what is already
there, or Rest day. A taken day adds a short question below the days: Add
alongside, or Replace one named routine, each with one line saying what happens.
The confirm button stays disabled until the choice is complete. Plan shows each
routine of the viewed week as a day header with its status words and an Options
menu: copies offer Edit routine, Change day and (only when it differs) Update
from library; every routine offers Take off this week, a destructive
confirmation. Originals taken off sit in a quiet "Taken off the … week" list
with Put back. Plan's outlined "Add a routine to the … week" is the only new
entry point there. Four Lucide icons (library, calendar, calendar-plus,
refresh-cw) are added; no new palette roles.

Measured exercises (0.1.10) reuse the logbook instead of adding a mode. A timed,
distance or cardio entry lists its fields in the order the effort is measured: a
carry's distance first, a hold's or cardio's minutes and seconds, then cardio's
distance, then any load. Every distance has an explicit m, km or mi choice right
after its field, upright and in landscape; above 130% font scale the fields stack.
Log stays the one primary action, with an outlined Stopwatch (the timer glyph)
beside it. While timing, the time gets a display-size tabular line and the actions
become a filled Stop (square) with an outlined Pause (pause) or Resume (play).
Stopping returns to Log with the measured time in its fields and one line saying
nothing is saved until Log. Discard is a quiet text action with a destructive
confirmation; a time typed over the measured one offers "Use the measured …".
Cardio adds a text-style Start rest, since it never rests by itself. While the
stopwatch times another exercise, this entry becomes a short notice with that
time, Go to and Pause stopwatch, as an open drop set does. A paused or stopped
effort elsewhere is a one-line strip under the exercise rail, and away from the
workout a bar with Pause or Resume and Open, stacked with the rest bar above
navigation. The ledger keeps its Set (# for cardio), Last time and Today columns;
the count line reads "Reached 0:30: 2 of 3 · 1 under, not counted" or cardio's
"Logged: … of …", and each effort says whether it reached the minimum or is extra.
Measured history leads with a Latest card, then one chart per measurement and
unit, then All sessions as the charts' text equivalent. The card and each session
row are spoken whole, every time beside its distance, so a card scrolled to a
sliver still has its words. The running time is spoken as "Stopwatch 1 minute 15
seconds, timing" and never announced every second. No pace, totals or scores are
drawn. Two Lucide icons (pause, square) are added; no new palette roles.

Loads name kg or plates per stack on every row. Assistance and per-dumbbell units
stay explicit; bodyweight has no load. Missing RIR is a dash, never zero. Older
comparable sets beyond today's rows fold behind a labeled Show all action.
Above 130% font scale, ledger rows become labeled blocks instead of squeezing
columns. Entry suggestions still use the existing comparison/working-set ordinal
logic; the display never sets a new target or logs a set. Native tabular numerals
align read-only values, entry values and the rest countdown.

Today is a session summary, not a dashboard: one surface with the scheduled or
active session's name, phase and working-set totals, a single primary Start or
Resume action, and a numbered read-only exercise list with targets or logged/target
counts. Other sessions stay startable below, each with its day block; the schedule
never shifts. A fresh Resume opens the first exercise still below its working
target (the first exercise when every target is met). An exercise already open in
a valid workout stays selected; manual exercise choice and partial finishing
remain available. Backup, rest-alert and phase notices follow. No streaks, scores,
projections or advice. After the week list, an "Outside the plan" section offers an
outlined Start empty workout and a quiet link to Your routines.

Below it, **This week** is a plain Monday–Sunday checklist for the current phase:
the date range, "Done X of N", then one list row per scheduled routine, so two
copies of one routine are two rows. Each row has the
routine's day block, its name, and its status: Done · date, In progress,
Partial · not counted, or Not done. A quiet outlined Start or Repeat button
follows; the featured routine's Start is on the card above, never twice. The card
above says why it is offered: scheduled for today; today's routine done, so the
next unfinished one; Rest day; or Week complete with rest or repeat. When a day
holds several routines, the card features the first unfinished one and one line
names the others ("Also on …") to start from the list. While a
workout is active, the list is read-only. Status is text, not color alone, and the
whole section uses the existing list and day-block motifs, without a progress ring
or metric hero. Extra workouts done this week are named in one line below the list
and are never counted.

Secondary screens share two quiet motifs: a day block (short weekday over the date)
for History and Plan day headers, and a numbered order badge that becomes a check
once the working target is logged. Badges are decorative to accessibility services;
their row supplies the words. History groups workouts by month with factual
working-set counts; its detail is a read-first set table with explicit corrections.
A finished workout's detail states whether it counts for its week. A partial one
with working sets on any exercise, added ones included, offers the explicit
"Count toward the week of …" checkbox, which never adds sets; an extra workout
says it is outside the plan. A workout of only warm-ups lists them beside its
0 working sets, so saved work never looks empty.
Exercise charts plot normal working sets only. When there are drop or rest-pause
sets, a one-line note says so (or that there are no charts at all), and they are
listed with their stages.
Exercise progress leads with the latest logged session and draws older sessions at
lower emphasis. Plan shows weekly working sets as a small ledger (this phase,
established baseline, advisory upper) before numbered day slots. The library keeps
search, filters, result count and New exercise above its open list; More
groups Training, Your data and Rest alerts, ending with the installed version.

The visual council drew pattern inspiration from the aligned previous/current
data in [Hevy](https://play.google.com/store/apps/details?id=com.hevy),
[Strong](https://play.google.com/store/apps/details?id=io.strongapp.strong) and
[Boostcamp](https://play.google.com/store/apps/details?id=com.bpmhealth.boostcamp),
and dated prior data in
[Alpha Progression](https://play.google.com/store/apps/details?id=com.alphaprogression.alphaprogression).
These are publisher screenshots, not proof of their interaction behavior.
No competitor artwork or screen implementation is included. Rebuild retains its
own offline, focused-exercise flow, rather than adopting a workout spreadsheet.

Minimum 48 dp touch targets, scalable labels, scrollable content with IME insets,
clear errors and bottom-reachable primary actions. Charts depict logged loads and
reps only, with textual equivalents and separate exercise/loading/unit identities.

The exercise library is an open, searchable native list reached from Plan or More,
not another root tab or workout builder. Type (All types, Sets of reps, Timed,
Distance, Cardio), equipment and muscle filters have explicit reset and empty states.
Swapping an exercise lists the slot's plan alternatives first and clearly labelled,
then same-movement and same-muscle suggestions from the library (filtered to the
plan's equipment and measurement type, never applied automatically), with the same
full-height picker one tap away — starting filtered to that muscle when opened from
a swap — and also adds exercises to a workout, a routine or a History correction. An
exercise already there is marked "in this workout" or "in this routine"; choosing it
again opens it.

Cable load units are visible near entry, with a labeled native selector on request.
Plates always means whole physical plates per stack, on the same machine. Never
equate plate counts with kg or change a saved set's unit because a preference changed.
Entry, dated previous rows, history corrections and chart filters name the unit;
switching clears unsaved load and isolates matching-unit suggestions. Library
preferences apply to future sessions; active entry selection changes the next set
without rewriting earlier sets. No palette or icon-family change accompanies this
feature.

Respect user font scale. Headers wrap outside fixed toolbar heights; confirmation
bodies scroll with independently stacked actions. Dialogs keep the platform pan for
the keyboard: the focused field stays visible, Done on a goal dialog's last field
saves, and the actions are whole once the keyboard closes. Forcing dialog windows to
resize was tried and rejected: Compose foundation 1.8 did not bring the focused
field back into view and its cursor handle relaid out every frame. The compact rest row consumes
safe horizontal/navigation insets and stays above the IME. During landscape
numeric entry, secondary chrome and the exercise picker temporarily give way to
exercise/loading context, side-by-side fields and Log, and rest controls. Only the
context, fields and Log are kept in view while typing. The set type, Finish set
and the short pause follow, a scroll away, so an open set never pushes the entry
out of the keyboard-shortened viewport.
Android Back dismisses the keyboard and restores navigation without logging.
Portrait entry scrolls its complete field/action group into view as the IME opens.
Relocation follows the measured viewport resize, not composition-time keyboard
insets, so the complete Log action remains visible after the layout settles.

Validation identifies and focuses the invalid field without clearing input.
Saving and target completion have explicit feedback; the countdown does not
announce every second. Its progress line is decorative and excluded from
accessibility semantics: the readable countdown supplies its meaning, and the
Material progress indicator's expanded semantics must not clip adjacent rest
buttons in Android's accessibility provider. History and saved notes are read-first, with explicit
correction/Add/Edit actions. Unsaved notes still use the durable navigation guard.
Library rows carry their name and metadata as one label, so a row clipped to a
sliver at a scroll edge is never exported as an unlabeled control. Scrolling
bodies sit beneath the header, phase chips and exercise rail stacked above
them, so a row scrolled partly under the top edge never takes the lower part of a
chip or pill in the accessibility provider. A body that passes under the header's
glass is covered there: the header is a traversal group that takes every tap on
its empty space, and bringing a row into view counts the strip under the header
as hidden (for that body's own scrolling only, never for what is inside it).
Native emulator geometry and semantics checks are evidence, not a claim of
physical-device or TalkBack speech certification.

Icons use the curated Phosphor Bold family: a 24 dp optical box with a rounded
outline about 2.25 dp thick, matching the semibold label weight and holding up
in dark mode, on the floating rest/alarm cards and beside 200% text. Workout, history, plan
and settings use barbell, clock-counter-clockwise, clipboard-text and sliders
glyphs. Don't mix in another family or another Phosphor weight. Keep the visible tab
labels and selected pill/color; selection never depends on an icon alone.
Utility icons share the same family and keep their existing accessible names
and 48 dp interactive parents (distinct from Material's 40 dp visual button).
The launcher and splash use the same barbell in Android's adaptive-icon safe zone.
See `docs/icons.md` for pinned provenance and packaged licensing.

**Home screen widget.** One adaptive, read-only widget ("Today") on the home
screen, built with native `RemoteViews` XML. It is a small copy of Today's own
card: the routine or workout name, one quiet line, then numbered rows.
On a scheduled day the rows are today's exercises with their plan targets
("2 × 8–12"); on a rest day, a finished day or a complete week they are the
week's routines by weekday ("Done", "Partial", "Not done" for a day gone, nothing
for a day still to come). The room under a short week previews the next workout
("Up next · Upper B · 7 exercises" and its first planned exercises), or on a
complete week recaps the last one ("Last workout · Thu 26 Nov · Upper B", then
"14 working sets · 48 min"; no best set or comparison). It shows whole or not at
all, past days give way to make it fit, and when it can't the subtitle names
what's next instead. Idle has no amber;
during a workout they are its exercises with their counts ("1/2"), the current
one an amber badge and bold, finished ones a ring check and muted, and an amber
Resume pill beside the name. While resting it becomes one large countdown
beside what comes next ("Next · Incline dumbbell press · Set 2 of 2") and last
time's set at that position as it was lifted ("Last time 22.5 lb/DB × 9"),
never presented as a target. The card is opaque `#FFFFFF` (light) or `#1D1B19`
(dark) with no borders; amber is only the current badge, Resume and the accent
"Rest" label, never a full fill. Rows are sized from the cell the launcher
actually gives (4×2 is anywhere from about 160 to 230 dp tall), from one to
seven, so the card fills its height; a short week sits centred instead.
Larger text trades rows for legibility and never clips. Text is set in the app's
own Archivo and Archivo Numerals: launchers ignore app fonts in widget layouts, so
the app draws each string as a white mask at the cell's exact width and the layout
tints it with the theme's colour resource, which keeps light and dark switching
live. The live rest countdown and stopwatch are the exception: the launcher ticks
them itself, so they stay in the system condensed face. Tapping opens
`Routes.WORKOUT` while a workout is active and Today otherwise, without
changing state. Live countdowns run only when exact alarms are available (the
platform `Chronometer` shows zero-padded `02:55`) and fall back to a static
"Until HH:mm". See `design-council/home-widget/decision.md`.
