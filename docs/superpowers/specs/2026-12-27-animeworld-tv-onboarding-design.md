# AnimeWorld TV onboarding: design

Plan 6 of AnimeWorld TV. Starts after plan 5, on a branch from it, and goes into `feature/animeworld-tv`.
Mockup: https://claude.ai/artifact/45uXH6uhWqeM4ejgGZKECj ("Guided steps"). Where the mockup and this document differ, this
document wins.

## Why

A new TV shows a welcome page, the extensions page and the player styles, and then Home. The phone app leads a new user
through much more: look, sources, player, sync, updates and tips. The TV should cover what the phone's onboarding covers,
adapted to a TV, and ask for the permissions it needs.

Decided by the user:
- It covers the same things as the phone's onboarding.
- It asks for the permissions the app might need.
- Guided steps: one page for each part, with Next and Skip setup.
- Changing the theme is animated.
- The setup can be run again from Settings.

Everything marked *(my call)* was filled in and can be changed.

## Goals

- Somebody who presses OK on Next all the way ends on Home with good defaults.
- Nobody reaches Home without having seen how to get sources.
- Each permission is asked for once, on the step that needs it, after a line that says why. No answer blocks the setup.
- A user with a phone answers only what belongs to the TV.

## Not included

- Light theme, expressive style, floating navigation, blur, battery alert, brightness, biometric lock, "only when charging"
  and "skip on low battery". The TV app doesn't have them, or a TV doesn't need them.
- Taking over the phone's theme color. The TV's color and card size stay its own.
- Changes to the phone's onboarding.

## Approaches

1. **Guided steps (picked by the user).** One page for each part, like the phone. Nobody misses sources or a permission.
   Costs the most presses, which is why Next has focus on every page and the phone way skips steps.
2. One checklist. Fewest presses, but sources are easy to miss.
3. Quick start with a row on Home for the rest. Shortest, but the rest may never be done, and Home gets a special case.

## The flow

| | With the remote | With the phone |
|---|---|---|
| 1 | Welcome | Welcome |
| 2 | | QR code, then the setup steps from plan 4, unchanged |
| 3 | Make it yours | Make it yours |
| 4 | Plug in sources | only if no extension is installed or being installed |
| 5 | Set up the player | Set up the player |
| 6 | Bring your data | only if neither a backup nor a sync account arrived in full |
| 7 | Never miss an episode | Never miss an episode |
| 8 | Three things to try | Three things to try |
| 9 | You're all set | You're all set |

- Whether steps 4 and 6 are needed is decided when the user gets to them, from what is on the TV then. Something that failed,
  was skipped or came in only partly counts as not there, and the step says so in its row. *(my call)*
- Plan 4's setup steps look and work as today, with their own way to go on. Only their end changes: it leads to "Make it yours"
  and not to Home, and it no longer marks the first run as done. "Skip setup" starts with step 3.
- The progress bar on top counts the steps of the way the user is on, from 3 to 8.
- **Next** has focus when a page opens. **Back** goes to the step before, and from the first one to Welcome.
- **Skip setup** is on every step. It asks first: "Skip the setup? Everything keeps its default. You find all of it in
  Settings, and extensions too." Skipping goes straight to Home.
- What the user changes is saved at once, as in Settings. Skipping or leaving undoes nothing.
- The first run counts as done when the user finishes or skips. If the app is closed before that, the next start begins at
  Welcome again, with what was chosen still set. Today an extension or a favorite is enough for the app to take the TV for one
  in use, so it has to remember that a first run has started. That is one new stored mark, on this TV only and in
  no backup. *(my call)*
- If Android ends the activity while an install or permission page is open, the user comes back to the same step.
- A TV that is already in use never sees any of this, as today. That includes TVs that finished the first run of plans 4
  and 5.
- Today's separate page "Pick a player style" goes away. It becomes the player step.
- If a phone sends something to play during the steps, the same rules as today. The steps wait underneath.
- If a phone starts a setup during the steps, its page opens on top as today. When it ends, the user is back on the step they
  were on, and the steps still to come follow from what has arrived. *(my call)*

## Running it again

Settings, About has "Run setup again", where the phone has "View Onboarding Again". It opens Welcome on top of Settings and leads
through the same steps, which show what is set now. Nothing is deleted or reset. Back from Welcome returns to that row, and
finishing or skipping goes to Home. If the app is closed in the middle, the next start opens Home, because the TV is set up. It is
there in every build. *(where it is and how it behaves: my call)*

## The steps

Each page has the title, one or two sentences and the buttons on the left, and at most five rows on the right. Rows are those of
Settings and store the same values. A row that has more behind it opens the same panel or page as in Settings, and Back
returns to that row.

**Make it yours.** The seven theme colors as circles, with sample covers below. Rows: Custom color (only with Custom), Card
size, AMOLED black, Color details from cover, Color vision correction (only where the TV supports it). Color vision is one row
here, and its type, mode and strength are in a panel behind it. The sample covers show the card size. They are drawn, not real
titles.

Resting on a color chooses it, and so does OK. Coming to the row of colors always lands on the current one, so passing through
changes nothing. *(my call)*

**Plug in sources.** Text: "AnimeWorld has no titles of its own. Extensions connect it to sites that do, and you choose which
ones to add." Rows: Allow installs, Add a repo (with the phone's keyboard if one is linked), Pick extensions (opens the
Extensions page, and Back returns). Each row says how far it is, such as "4 installed". With no extension, Next asks nothing,
but the last page says that sources are missing.

**Set up the player.** The three styles as pictures. Rows: Turn on subtitles by itself, Preferred languages, Size, font and
color (opens the subtitle page with its preview).

**Bring your data.** Rows: Sign in to sync (both ways of plan 5's sign-in page), Restore a backup (plan 5's restore page). After
either one the user returns here and the row says what came in. If both are used, the first sync runs after the restore, as in
plan 4.

A backup can hold settings too. They would undo what the user has just chosen, so on this step the part "Settings" of a restore is
off. Whoever wants the old settings can turn it on. A restored backup must never mark this TV's first run as done or as started.
*(my call)*

**Never miss an episode.** Rows: Check for new episodes, How often, Show notifications. With the check off the other two are
hidden. The values are those of plan 5's update settings. The check is on by default, so if the user presses Next here without
having answered, Android's question comes up once, and any answer leads on. *(my call)*

**Three things to try.** A sample cover and three lines: "Hold OK on a title" opens a sample menu, "Left and Right in the
player" jumps 10 seconds, "Down in the player" opens the episodes. A line gets a check mark when the user does it. The first is
tried on the sample cover. For the other two, OK on the line opens a drawn player page that reacts to those keys, and Back closes
it. Nothing has to be tried. *(my call; in the mockup, OK on a line only checks it off)*

**You're all set.** Confetti, one line for each step with what is set, and "Start watching" with focus. A line with something
missing has a warning sign: no sources, or notifications off while the check is on. OK on a line opens that step, where the button
says "Done" and returns here.

## Permissions

| Permission | When | Without it |
|---|---|---|
| Install apps | "Allow installs" on the sources step, or before the first extension that is an app | CloudStream plugins still work; Aniyomi extensions and app updates don't |
| Notifications, Android 13 and newer | "Show notifications" on the updates step, or Next there while the check is on | New episodes still show in Updates |
| Local network, Android 17 and newer | when the user chooses the phone, as today | The phone can't link |

- The TV app has never asked for notifications. This is the first place that does. Whoever already uses the app finds the same
  row in Settings, next to the update check. *(my call)*
- Android shows its notification question only until it was refused twice. After that the row opens the app's page in
  the TV's settings. If the TV has no such page, a panel says where to look, as for installs.
- The rows check again whenever the user comes back to the app.
- The TV app lists camera and fingerprint permissions only because shared code does, and never asks for them. They are
  removed from the TV's manifest, after checking that nothing on the TV uses them. *(my call)*

## Motion

- **Theme change:** the old screen stays frozen on top while the new colors open as a growing circle, over 700 ms, from the color
  that has focus. It starts when the focus has rested on a color for 500 ms, so that moving across the row doesn't start seven. It isn't
  a rest while Left or Right is held down. OK starts it at once. A new color during a sweep ends the first one. AMOLED black does the same from its switch.
- The same animation runs in Settings, Appearance, so both places behave alike. There a color changes only with OK, as today.
  *(my call)*
- The phone has this as `ColorSweepHost` (`kmpuiviews:feature:onboarding`). The TV should use that code and not a copy. Where it
  has to move for that is left to the builder.
- **Between steps:** the picture on the left changes its shape, the progress bar moves on, and rows come in one after another.
- **Reduced motion:** with animations off in the TV's settings, all of this changes at once, without sweep and confetti.
- Focus is never lost or moved by an animation.

## Constraints

- In `animeworldtv`, no new module, with Compose for TV.
- Works with the remote only. Every page has a focused item at any time.
- Text stays readable and nothing is cut off at font scale 1.3 and with large cards.
- Focus and the flow are tested with real key events, as in the earlier plans.
- No tables, settings or messages to the phone are added beyond what is described here.

## What would make it a failure

- Somebody can't get past a page, or lands on Home with no idea why it is empty.
- Setting up with the phone feels longer than before.
- The user of a TV that is already set up is asked again.

## Left to the builder

File layout, how the steps are kept in the navigation, the shapes and icons, exact wording that isn't quoted here, and how the
sample covers and the drawn player look.
