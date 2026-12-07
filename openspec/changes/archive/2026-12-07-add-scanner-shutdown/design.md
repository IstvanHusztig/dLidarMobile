# Design

## Context

See proposal.md for the motivation. What shapes the approach:

- **The protocol had no shutdown command when this change began.** `docs/protocol-open-questions.md` and the commands
  the app knows (`hello`, `status.get`, `info.get`, `recording.start`, `recording.stop`,
  `wifi.connect`, `wifi.status`, `log.get`) contain nothing for power. The scanner's own protocol
  document is not in this repository, so the command is a proposal to the scanner team.
- **Optional features are gated on `hello`.** `SessionHandshake` turns hello's command list into
  `ScannerInput.FeaturesKnown`, the reducer into `ScannerSnapshot.canControlRecording`,
  `canSetUpWifi` and `canReadLog`, and `StatusUiState.from` into what the screen offers.
- **Feature ports sit beside the repository.** Wi-Fi and the log are their own domain ports
  (`ScannerWifi`, `ScannerLog`), implemented in `:data:scanner` over `LiveSessionSource`.
- **Disconnect was a `TextButton` in the top bar** of `StatusScreen`; the app bar has no "under".
  `AppRoot` owns navigation and the Back handler: on the status screen Back disconnects and
  opens the connect screen.
- **The repository reconnects by itself** after a dropped link, until `disconnect()` is called.
- `StatusViewModel` already runs timed waits on `viewModelScope`, and its tests use virtual time
  (`StandardTestDispatcher`, `advanceTimeBy`).

## Goals / Non-Goals

**Goals:**
- The behaviour in `specs/scanner-shutdown/spec.md`, built the way recording control and Wi-Fi
  setup are built (architecture.md: ports in the domain, one class per use case, state from the
  ViewModel, no logic in composables).
- Everything testable on the JVM: countdown with virtual time, command against `FakeScanner`.
- A command proposal precise enough for the scanner team to answer.

**Non-Goals:**
- The scanner-side implementation (the command, the right to power the Pi off).
- Reboot, a scheduled shutdown, or shutting down from the connect screen.
- Stopping a recording as part of the shutdown; the user stops it first.
- A setting for the countdown length.

## Decisions

### 1. The command: `system.shutdown`

Proposed by the app and made binding by the scanner side on 2026-12-07 (question 38 in
`docs/protocol-open-questions.md`):

- Request: no arguments (any argument is `bad_request`). Answer at once: `{"accepted":true}`.
  No `result` event. Listed in `hello`, and only when the scanner can power off; protocol
  stays 1; like every request it needs the bond.
- No `busy`: a preparing, running or finalizing recording is stopped and saved completely, then
  the Pi powers off, at least 2 s after the answer. So the app does not block the button during
  a recording.
- A second request while a shutdown is under way answers `{"accepted":false}`.
- The app reads the answer leniently: any `ok:true` counts as accepted, whatever the fields.
- The app closes the link as soon as the scanner accepted, so it does not see the recording's
  last state events; the scanner saves the recording either way.

*Alternatives:* `power.off` (equally good; `system.` leaves room for `system.reboot`); a `result`
event after the answer (pointless, the link is gone by then); `busy` during a recording (the
app's first, conservative proposal; the user chose save-first on the scanner side).

### 2. A new domain port `ScannerPower`, not a method on `ScannerRepository`

`interface ScannerPower { suspend fun shutDown(): Outcome<Unit> }`, implemented by
`ScannerPowerImpl` in `:data:scanner` over `LiveSessionSource`, with the same pre-checks as
`ScannerWifiImpl.requestProblem()`: `IncompatibleProtocol`, `NotConnected`, `NotSupported`.
`ScannerSnapshot` gains `canShutDown`, set from `FeaturesKnown(shutdown = …)`.

*Why:* ISP, and it is the shape Wi-Fi and the log already have; `ScannerRepositoryImpl` does not
grow. *Alternative:* `repository.shutDown()` next to `startRecording()`; less code, but the
repository would gain another reason to change.

### 3. The use case owns "accepted means stop reconnecting"

`ShutDownScanner(power, repository)`: calls `power.shutDown()`; on `Outcome.Ok` it calls
`repository.disconnect()` and returns Ok; a failure is returned unchanged. The rule sits in the
use case because it is an app rule, not a protocol one. The scanner's delay of at least 2 seconds means the
disconnect normally happens before the link drops; if the link drops first, the repository
shows a reconnect attempt for a moment and `disconnect()` ends it.

### 4. The countdown lives in `StatusViewModel`

One `MutableStateFlow<Shutdown?>` plus one `Job`:

```
sealed interface Shutdown {            // in StatusUiState
    data class Countdown(val secondsLeft: Int) : Shutdown
    data object Sending : Shutdown
    data object Done : Shutdown
}
```

- `StatusAction.ShutDown`: only when `state.value.canShutDown` and no shutdown is active; clears
  the failure, then the job emits `Countdown(5)` … `Countdown(1)` with `delay(1.seconds)`
  between, then `Sending`, calls the use case, and ends in `Done` or in `null` plus
  `shutdownFailure`.
- `StatusAction.CancelShutdown`: acts only in `Countdown`; cancels the job, sets `null`.
- `StatusAction.Disconnect` also resets the shutdown state: the ViewModel outlives the screen,
  and the next visit must start clean.
- A collector in `init` cancels a running countdown when `canShutDown` turns false, which is
  when the connection is no longer live. It does not touch `Sending` or `Done`. A recording
  that starts does not cancel it.
- `Done` survives the disconnect the use case causes: it is separate state, not derived from the
  snapshot. The failure is cleared when a countdown starts and when the connection becomes
  `Connected` again (not on every connection change, or a failure caused by a dropped link would
  vanish at once).
- `StatusUiState` gains `showShutdown` (live and `hello` answered: compatibility is
  `Compatible`), `canShutDown` (shown, and the snapshot's `canShutDown` is true), `shutdown`,
  and `shutdownNotConfirmed`. `combine` gets two more flows; with seven inputs
  it needs the vararg form or a small holder for the ViewModel's own state.

*Why the ViewModel:* the countdown survives rotation, runs on `viewModelScope`, and is tested
with virtual time. *Alternative:* a `LaunchedEffect` timer in the composable; it restarts on
rotation and puts a rule into the UI.

The countdown is not extracted into a use case: it is presentation timing, like `STATE_WAIT`.
`COUNTDOWN_SECONDS = 5` is an app-choice constant in the ViewModel's companion.

### 5. Placement: one column with Disconnect, in the top bar

Decided by the user on the phone, after a row under the top bar and a single line were tried:
the top bar's actions end in a column with **Shutdown** on top and **Disconnect** under it, both
as wide as the column. Both are filled `Button`s, the look of Start and Stop recording, each
in its own colour: Shutdown in the error colour (as Stop recording), Disconnect in the
secondary colour. The buttons are 36 dp high instead of a full 48 dp touch target and 6 dp
apart, so the pair stays compact (asked for by the user); the bar is 96 dp high to hold both. The scanner
name is larger (`headlineMedium`) and ends in an ellipsis when it does not fit.

The button is shown disabled, not hidden, on a scanner without the command (decided by the user
after the first build: a hidden button looked like a missing feature). This differs from
recording control and Wi-Fi setup, which are hidden on older scanners. No text explains the
disabled button (the user did not want a text line under the bar). A shutdown that was not
confirmed is shown as a notice with the other notices.

*Alternatives tried or considered:* a row under the top bar with the button and a hint (first
build); Shutdown left of Disconnect in one line (the scanner name was cut short); an overflow
menu (hides a rarely used but important action).

### 6. Overlay: a scrim inside `StatusScreen`, not a `Dialog`

`StatusScreen` wraps its `Scaffold` in a `Box`; while `state.shutdown != null` a full-size scrim
(`MaterialTheme.colorScheme.scrim` at 70 %) is drawn over it, top bar included. The scrim
consumes every pointer event; the scaffold underneath gets `clearAndSetSemantics {}` so TalkBack
cannot reach it. Centred on the scrim:

- `Countdown`: "Shutting down in" and the seconds in a large type style, then Cancel
  (`action_cancel` exists). The text is a polite live region.
- `Sending`: "Shutting down…", no button.
- `Done`: "The scanner is shutting down.", a note that a running recording is saved first and
  the power may be cut only when the scanner's status light is off and the Pi's green light has
  stopped flashing, then Close, which sends `StatusAction.Disconnect`
  (already navigates to the connect screen in `StatusRoute`; disconnecting twice is harmless).

*Why not `AlertDialog`:* the request is the screen itself grayed out with the time on it; a scrim
in the same composition is also simpler to test in the existing Robolectric screen tests than a
dialog window. Colours come from the theme, so both high-contrast themes work.

### 7. Back handling in `StatusRoute`

`StatusRoute` adds `BackHandler(enabled = state.shutdown != null)`: `Countdown` →
`CancelShutdown`; `Sending` → nothing; `Done` → `Disconnect` and navigate. It is composed inside
the status branch, after `AppRoot`'s handler, so it wins while enabled; otherwise Back keeps its
meaning (disconnect, connect screen). `:presentation` gets no new dependency.

## Risks / Trade-offs

- [The answer is lost although the Pi powers off] → The notice says the shutdown was not
  confirmed and the scanner may still be on; the app keeps reconnecting, and the connection
  state tells the rest.
- [The user cuts power too early after "The scanner is shutting down"] → The app cannot see the
  Pi halt once the link is gone. The overlay says to wait until the status light is off and the Pi's green activity light
  has stopped flashing (the status light alone goes off as soon as a recording is saved); how
  long the halt takes has not been measured yet.
- [An accidental press] → The 5-second countdown with Cancel is the confirmation; there is no
  second dialog.
- [The buttons are lower than a full touch target and close together] → Asked for by the user;
  a wrong press on Shutdown still has the countdown, and Disconnect is undone by reconnecting.
- [A disabled button without an explanation on an older scanner] → Accepted by the user.

## Migration Plan

No data or settings change. Older scanners do not list the command; with them the app shows the
disabled button and is otherwise as today. Rollback is reverting the change.

## Open Questions

- How long the Pi takes to halt after the answer has not been measured (the scanner side leaves
  that to the first shutdown from the phone). It may refine the overlay's text, nothing else.
