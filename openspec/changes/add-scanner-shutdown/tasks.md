# Tasks

Groups 1 to 5a record the first design (a `busy` answer, a button row with a hint under the
top bar, no shutdown during a recording). Group 5b replaced those parts; the spec and the
design describe the result.

## 1. Protocol question for the scanner side

- [x] 1.1 Add question 38 to `docs/protocol-open-questions.md` (section "Later phases"): the proposed `system.shutdown` (no arguments, answer `{"accepted":true}`, power off at least 1 s after the answer, `busy` during a recording, listed in `hello`, protocol stays 1), the app's current behaviour (button hidden unless listed, disabled during a recording, any `ok:true` counts as accepted), and the three open points from design.md; verify the entry follows the format of questions 35 and 37 and its **Answer** says "Not in the spec; asked of the scanner side" with the date

## 2. Domain

- [x] 2.1 Add `canShutDown` to `ScannerSnapshot` (KDoc: true when this connection's hello listed `system.shutdown`), default false; verify `./gradlew :domain:test` still passes
- [x] 2.2 Add the port `ScannerPower` (`suspend fun shutDown(): Outcome<Unit>`) in `domain/port`; verify the module compiles
- [x] 2.3 Add the use case `ShutDownScanner(power, repository)` to `ScannerUseCases.kt`: on `Outcome.Ok` it calls `repository.disconnect()`, a failure is returned unchanged; verify with new unit tests (accepted disconnects exactly once; `Busy`, `Timeout` and `LinkLost` do not disconnect)
- [x] 2.4 Describe the port, the use case and the snapshot flag in `architecture.md` (sections 2 and 4); verify the text matches the code's names

## 3. Scanner data layer

- [x] 3.1 Add `SystemShutdownCommand` (name `system.shutdown`, no arguments, decode accepts any result object) in `data/scanner/command`; verify with a test that `{}` and `{"accepted":true}` both decode
- [x] 3.2 Add `shutdown` to `ScannerInput.FeaturesKnown`, set it in `SessionHandshake` from hello's command list, map it to `canShutDown` in `ScannerStateReducer`, and reset it with the other features in `ScannerRepositoryImpl`; verify with tests that the flag is true only when hello lists the command and false again after the link drops
- [x] 3.3 Add `system.shutdown` handling to `FakeScanner` in `:testing` (a current-commands list that includes it, a list from before it, a settable answer: accepted, `busy`, or no answer); verify the existing `:data:scanner` tests still pass
- [x] 3.4 Implement `ScannerPowerImpl` over `LiveSessionSource` with the pre-checks `IncompatibleProtocol`, `NotConnected`, `NotSupported`; verify with a new `ShutdownTest` against `FakeScanner`: accepted → Ok and exactly one request; `busy` → `DomainError.Busy`; no answer → `Timeout`; link dropped before the answer → `LinkLost`; command not listed → `NotSupported` and nothing sent

## 4. Status ViewModel and UI state

- [x] 4.1 Add `StatusAction.ShutDown` and `StatusAction.CancelShutdown`, and to `StatusUiState` the fields `showShutdown`, `canShutDown`, `shutdown` (`Countdown(secondsLeft)`, `Sending`, `Done`) and `shutdownFailure` (`Busy`, `NotConfirmed`), derived in `StatusUiState.from`; verify with tests in `StatusViewModelTest` (the `controls follow the snapshot` style): shown only when live, compatible and `canShutDown`; enabled for idle, error, unknown and missing status; disabled for preparing, recording, finalizing
- [x] 4.2 Implement the countdown in `StatusViewModel` as in design.md decision 4 (inject `ShutDownScanner`; `COUNTDOWN_SECONDS = 5`); verify with virtual-time tests: 5 → 1 one second apart and no request before zero; exactly one request at zero, then `Sending`; Cancel stops it and nothing is sent even after 10 s; a second ShutDown during a countdown is ignored; a new countdown after Cancel starts at 5
- [x] 4.3 Stop the countdown when the connection is no longer `Connected` or the recording state becomes preparing, recording or finalizing, without touching `Sending` and `Done`; verify with tests that nothing is sent in either case, also not after a reconnect
- [x] 4.4 Handle the outcome: Ok → `Done` (kept although the snapshot becomes Disconnected); `Busy` → failure `Busy`; any other error → `NotConfirmed`; the failure clears when a countdown starts and when the connection becomes `Connected` again; verify each with a test, including that a `LinkLost` failure stays visible while the app reconnects

## 5. Status screen

- [x] 5.1 Add the strings to `presentation/src/main/res/values/strings.xml`: Shut down, "Stop the recording first", "Shutting down in", the seconds, "Shutting down…", "The scanner is shutting down.", Close, and the two failure notices; verify `./gradlew :presentation:lintDebug` reports no missing or unused string
- [x] 5.2 Add the button row under the top bar (design.md decision 5) and the failure notice next to the existing notices; verify with tests in `StatusScreenTest`: the button is present on all three tabs when `showShutdown`, absent otherwise, disabled with the hint when `canShutDown` is false, and sends `StatusAction.ShutDown`; each failure shows its notice
- [x] 5.3 Add the scrim overlay (design.md decision 6); verify with tests in `StatusScreenTest`: `Countdown(3)` shows "3" and Cancel, and Cancel sends `CancelShutdown`; while the overlay is shown, clicking Disconnect, a tab or Start recording sends nothing; `Sending` shows no button; `Done` shows Close, which sends `Disconnect`
- [x] 5.4 Add previews for the countdown overlay in the dark and the light theme; verify both render in Android Studio with readable contrast

## 5a. Button visible on scanners without the command

- [x] 5a.1 Show the button whenever the scanner is connected and answered hello; add `shutdownBlock` (`ScannerTooOld`, `Recording`) to `StatusUiState` and the hint "Update the scanner to shut it down from the phone"; verify with tests in `StatusViewModelTest` (shown and off for a scanner without the command, hidden before hello is answered, the scanner reason wins over a recording, the action sends nothing) and `StatusScreenTest` (disabled with the hint on all three tabs)
- [x] 5a.2 Check on the phone against the real scanner, which does not list `system.shutdown`: the button is shown disabled with the hint on every tab, and pressing it does nothing

## 5b. Final layout and the scanner's binding contract

- [x] 5b.1 Move the button into the top bar: one column with Disconnect, Shutdown on top, both filled like Start and Stop recording in their own colours, compact (36 dp high, 6 dp apart), label "Shutdown", larger scanner name, no hint text; verify with `StatusScreenTest` (Shutdown above Disconnect with the same left edge; disabled on all tabs for a scanner without the command) and on the phone
- [x] 5b.2 Follow the binding contract (question 38): the button is enabled during a recording and a recording no longer stops the countdown; `busy` handling removed, every failure is "not confirmed"; the accepted overlay adds the note about the recording and the status light; `FakeScanner` plays the contract (saves a recording first, `accepted:false` for a second request); verify with `ShutdownTest`, `StatusViewModelTest` and `StatusScreenTest`
- [x] 5b.3 Record the binding scanner answer under question 38 and update `architecture.md`; verify the texts match the code

## 6. App wiring

- [x] 6.1 Create `ScannerPowerImpl` and `ShutDownScanner` in `AppContainer` and pass the use case to `StatusViewModel` in `StatusRoute`; verify `./gradlew assembleDebug` succeeds
- [ ] 6.2 Add the `BackHandler` in `StatusRoute` (design.md decision 7): countdown → cancel, sending → nothing, done → disconnect and connect screen; verify on a phone or emulator that Back cancels the countdown and the app stays connected on the status screen

## 7. Integration checks

- [x] 7.1 Run `./gradlew test` and verify every module's tests pass
- [x] 7.2 Check on a phone against a real scanner that does not list `system.shutdown` yet: everything else as before (the button itself is checked in 5a.2)
- [ ] 7.3 With the scanner build that lists `system.shutdown` (dev board, version "12a41e6-dirty"): verify on the phone the countdown, Cancel, Back, a full shutdown (the Pi powers off, the app shows "The scanner is shutting down", Close opens the connect screen, no reconnect attempts) and a shutdown during a recording (the recording is saved); record the result in `docs/roadmap.md` and how long the halt takes under question 38
