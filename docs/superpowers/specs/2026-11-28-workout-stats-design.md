# Workout log and stats page: design

Date: 2026-11-28

## Goal

Today CronoRep only counts one rest at a time. It keeps no history.
After this work, the app keeps a log of each gym session: the sets, the work
time and the rest time. A stats page shows the log. Two new buttons make the
log accurate: **Long rest** and **End**.

The work is for the Wear OS app (`app/`), the Android phone app (`mobile/`)
and the Apple Watch app (`apple/Watch/`).

## Decisions

- **One tap per set stays.** A tap anywhere means "set done, start the rest".
  The user does not tap when a set starts. (Chosen by the user on 2026-11-28.)
- **The work clock starts by itself.** Work time of a set = the time from the
  end of the rest to the next tap.
- **Long rest is a second rest time.** It has its own button and its own
  configured time (default 3:00). It also marks "next exercise" in the log.
- **The log stays on the device.** No server, no account, no sync between the
  phone and the watch. Each device keeps its own log.
- **Stats are free.** The trial and the paywall do not change.

## Not in scope

- Exercise names, weights or reps.
- Sync of the log between devices. Apple Health or Health Connect.
- Charts.
- Delete or edit of one workout.
- A version number change. The user decides when to release.

## How a workout is recorded

Words: a **tap** is a normal rest tap or a Long rest tap. The **rest end** is
the time of the last tap plus the rest time of that tap.

1. **First tap.** No workout is open: a workout starts. Set 1 is done. Its work
   time is not known, so it is saved as 0 and shown as "–".
2. **Tap after the rest end.** The open set closes with its full rest time. A
   new set is added. Its work time = now − rest end.
3. **Tap during a rest.** The rest starts again (as today). No set is added.
   The rest time that already passed stays in the rest total of the set.
4. **Long rest tap.** The same as rules 2 and 3, but the rest uses the long
   rest time and the set gets the mark "long rest". A set with this mark is
   the last set of an exercise. The last tap decides: a normal tap during a
   long rest starts a normal rest and removes the mark.
5. **End (manual finish).** During a rest: the set keeps the rest time that
   passed. After the rest end: the time since the rest end is saved as one
   last set (the user did the last set and pressed End, not a rest tap).
6. **Automatic finish.** When 30 minutes pass after the rest end with no tap,
   the workout is stale. The app closes it at the rest end. The time after the
   rest end is dropped. A stale workout with fewer than 2 sets is not saved.
   The app checks this at app start, at each tap and when the stats page opens.
7. **The workout does not depend on the timer screen.** If the user leaves the
   app and comes back in less than 30 minutes, the next tap continues the same
   workout. The open workout is saved on the device after each tap.

Numbers of a saved workout:

- start time, end time, duration
- sets (count), exercises (count)
- work time (sum), rest time (sum)
- per set: work time, rest time, "long rest" mark

Exercises = the number of groups when the set list is cut after each
"long rest" set.

The log keeps the newest 100 workouts.

## Screens

### Timer screen (all three apps)

- While a workout is open, two small buttons show at the bottom:
  **LONG** and **END** on the watches, **Long rest 3:00** (the configured
  long rest time) and **End** on the phone.
- **Long** starts a long rest. The app plays the same tick as a normal tap.
- **End** opens the stats page. The stats page shows the open workout with a
  **Finish workout** button. So a wrong tap on End does no damage.
- The dim line under the time shows the set number: `set 3 · total 1:42`.
  During the rest it is the set that is done. After the rest end it is the
  next set.
- When no workout is open, one small **STATS** button shows at the bottom of
  the watch screens, if the log is not empty. The phone app always shows a
  **Stats** button at the top left.
- **Minimalist mode hides these buttons** on the timer screen. On the watches
  the stats page is then reached from the settings. The **Stats** button of
  the phone app stays, as the Settings button does.
- A tap on a button does not start a rest. A tap anywhere else still does.
- The trial server note at the bottom shows only when no button row shows.

### Stats page (all three apps)

From top to bottom:

1. **Now** (only when a workout is open): sets, work time, rest time and a
   **Finish workout** button. Finish saves the workout, stops the timer and
   puts the workout at the top of the list.
2. **Last 7 days:** number of workouts, total work time, total rest time.
3. **Workouts**, newest first. One row each: date and start time, duration,
   sets, exercises, work time, rest time. The Wear OS page shows the newest
   20, so the list stays short on the watch.
4. A tap on a row opens the **sets list** of that workout: set number, work
   time, rest time. A long rest shows in orange.
5. Empty log and no open workout: "No workouts yet. Tap after each set. Press
   End when you finish."

Durations under 1 hour show as `m:ss`. Longer ones show as `1 h 05 min`.

### Settings

- **Long rest time:** `−` and `+` in 5 second steps, 10 s to 10 min, the same
  limits as the rest time. Default 3:00.
- **Stats** button on the watches (Wear OS: a new 4th page with the long rest
  time and the Stats button. Apple Watch: in the settings sheet). The phone
  needs none: its Stats button is always on the timer screen.

## Code

### Android: `shared/`

- `WorkoutLog.kt` (new, pure Kotlin, no Android):
  - `data class SetEntry(workMs, restMs, longRest)`
  - `data class Workout(startMs, endMs, sets)` with `workMs`, `restMs`,
    `durationMs`, `exercises`
  - `data class ActiveWorkout(startMs, sets, openWorkMs, openLong,
    openRestMs, restStartMs, restPlannedMs)` with `restEndMs`, `setNumber`
  - `object WorkoutMath`: `start`, `tap`, `isStale`, `finish`, `append`,
    `totalsSince`, `formatDuration`, and a text codec (`encodeHistory`,
    `decodeHistory`, `encodeActive`, `decodeActive`). The codec is plain text,
    not `org.json`, because `org.json` is a stub in local unit tests.
- `Workouts.kt` (new): one object with Compose state (`history`, `active`).
  `load`, `onRestTap`, `finish`, `closeIfStale`, `preview`. It saves to the
  `cronorep` SharedPreferences. Times are `System.currentTimeMillis()`.
- `RestTimer.kt`: `longRestSeconds`, `changeLongRest`, `setLongRest`.
- `WorkoutMathTest.kt` (new): unit tests for every rule above.

### Android: `app/` (Wear OS) and `mobile/` (phone)

- `MainActivity.kt` (both): `restartTimer(long)`, `finishWorkout()`, a
  `showStats` state, `Workouts.load`.
- `app/.../WorkoutScreens.kt` (new): the button row, the stats page and the
  sets list for the watch.
- `mobile/.../StatsScreen.kt` (new): the stats page and the sets list for the
  phone. `TimerScreen.kt` gets the buttons. `SettingsScreen.kt` gets the long
  rest time.

### Apple Watch: `apple/Watch/`

- `Workouts.swift` (new): the same model and rules in Swift, and
  `final class Workouts: ObservableObject`. It saves JSON (Codable) to
  `UserDefaults`.
- `StatsViews.swift` (new): the stats page and the sets list.
- `RestTimer.swift`: `longRestSeconds`, `restart(long:)`, `stop()`.
- `Views.swift`: the button row, the set number, the settings entries.
- `CronoRepApp.swift`: makes the `Workouts` object.

## Errors

- Android: a stored line that the app cannot read is skipped. One bad workout
  never breaks the list.
- Apple Watch: stored data that the app cannot read gives an empty log.
- A clock that jumps back gives 0, never a negative time.

## Tests

- Android: JVM unit tests in `shared/` for `WorkoutMath`. Then
  `./gradlew :shared:testDebugUnitTest :app:assembleDebug :mobile:assembleDebug`.
- Apple Watch: no Mac here. The Swift code follows the tested Kotlin rules
  line by line. The first real build is the next Codemagic run.

## Docs

- `README.md` and `README.es.md`: one new feature row.
- `docs/store/privacy-policy.html`: the workout log is saved on the device
  and is not sent to us.
