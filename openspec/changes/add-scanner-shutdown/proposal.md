# Proposal

## Why

The scanner is a Raspberry Pi that is turned off cleanly only by holding its push button for
5 seconds; cutting its power instead risks a damaged file system or a lost recording. The phone
is already the scanner's control surface, so it should be able to shut the scanner down too,
without reaching for the device.

## What Changes

- A **Shutdown** button in the status (main) screen's top bar, in one column with
  **Disconnect** (Shutdown on top), on every tab, while the scanner is connected. On a scanner
  whose `hello` does not list the shutdown command it is shown disabled, so the user sees that
  the function exists.
- Pressing it starts a **5-second countdown**. Meanwhile the whole status screen is grayed out
  and takes no input; the remaining seconds are shown with a **Cancel** button. Cancel (or the
  system Back button) aborts, and nothing is sent.
- The countdown also aborts by itself when the connection drops.
- When the countdown ends, the app sends the shutdown command. Once the scanner accepts, the app
  stops reconnecting and the grayed-out screen says that the scanner is shutting down, that a
  running recording is saved first, and when the power may be cut; **Close** returns to the
  connect screen. When the scanner answers with an error or does not answer, the status screen
  comes back with a notice.
- The button works during a recording too: the scanner stops and saves the recording before it
  powers off.
- **New protocol command `system.shutdown`** (protocol stays 1), proposed by the app and built
  on the scanner side during this change; the binding contract is question 38 in
  `docs/protocol-open-questions.md`.
- The scanner name in the top bar is larger.

## Capabilities

### New Capabilities
- `scanner-shutdown`: shutting the scanner down from the status screen: when the button is
  offered, the countdown with cancel, sending the command, and what the app does after the
  scanner accepts, refuses or does not answer.

### Modified Capabilities

None. The project has no specs yet.

## Impact

- **Protocol / scanner side:** a new command `system.shutdown`, listed in `hello` (scanner
  change `phone-shutdown`; the power-off right already existed for the push button).
- **domain:** a new port and use case for shutdown; `ScannerSnapshot` gains `canShutDown`.
- **data/scanner:** the command, its gate on `hello`, the port's implementation.
- **presentation:** `StatusViewModel` (countdown, cancel, sending), `StatusUiState`,
  `StatusAction`, `StatusScreen` (button row and overlay), strings.
- **app:** wiring in `AppContainer` and `AppRoot` (navigation after shutdown, Back cancels the
  countdown).
- **docs:** `protocol-open-questions.md` (question 38), `roadmap.md`.
- No new dependencies, no new Android permissions.
