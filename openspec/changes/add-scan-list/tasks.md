# Tasks

## 1. Protocol question for the scanner side

- [x] 1.1 Add question 39 to `docs/protocol-open-questions.md`: the proposed `scans.list`, `scans.rename`, `scans.delete` (design decision 1), the open points, and the app's behaviour until it is answered; verify the text matches design.md
- [x] 1.2 Send the proposal to the scanner-side agent and record its answer under question 39 (binding since 2026-12-07, as proposed; recorded under question 39)

## 2. Domain

- [x] 2.1 Add `Scan`, `ScanPage` and `ScanName.check` with `ScanNameProblem`; verify with `ScanNameTest` (empty, same, too long, bad characters, leading dot or space, trailing space, existing name, valid names)
- [x] 2.2 Add the port `ScannerScans`, the use cases `ListScans`, `RenameScan` (checks the name first), `DeleteScan`, and the `DomainError` cases the answers need; verify with use-case tests
- [x] 2.3 Add `canListScans`, `canRenameScans`, `canDeleteScans` to `ScannerSnapshot`; verify the module compiles

## 3. Data

- [x] 3.1 Add `ScanCommands.kt`, the DTOs and `ScanMappers.kt`; verify with mapper tests (optional fields missing, unknown fields ignored)
- [x] 3.2 Extend `FeaturesKnown`, `SessionHandshake` and the reducer with the three flags, reset on a new connection; verify with reducer and handshake tests
- [x] 3.3 Add `ScannerScansImpl` over `LiveSessionSource` with the pre-checks; extend `FakeScanner` (scan list with paging, rename, delete, errors, a new scan when a recording ends, a command set without the scan commands); verify with `ScansTest` (two pages, rename ok / exists / not_found / bad_request / busy, delete ok / not_found / busy, not supported, not connected, timeout)

## 4. Presentation logic

- [x] 4.1 Add `ScansUi`, `ScanRow`, `RenameUi`, `DeleteStep` and the scan actions to the UI state; verify with state tests (card null when not live, unsupported, per-row enabled flags, recording scan blocked)
- [x] 4.2 Add `ScansController` with the list reads (on connect, recording end, refresh, load more, after rename/delete); verify with `ScansControllerTest`
- [x] 4.3 Add rename to the controller (dialog state, validation, one request, error keeps the dialog); verify with `ScansControllerTest`
- [x] 4.4 Add the delete countdown and send (5→1, one request, cancel, link drop, not confirmed, list read again); verify with `ScansControllerTest`
- [x] 4.5 Wire the controller into `StatusViewModel` (combined state, forwarded actions, reset on Disconnect, mutual block with Shutdown); verify with `StatusViewModelTest`

## 5. Screen

- [x] 5.1 Turn `ShutdownOverlay` into the shared `CountdownOverlay`; verify the existing shutdown screen tests still pass unchanged
- [x] 5.2 Add `ScansCard.kt` (card, rows, icons, empty / loading / failed / unsupported lines, Show more (replaced in 5a)) under the Recording card, and the strings; verify with `StatusScreenTest` (rows shown, order, disabled actions, unsupported line, actions sent)
- [x] 5.3 Add the rename dialog (built as a card on the overlay, see design); verify with `StatusScreenTest` (pre-filled name, problem text, Save disabled, actions sent)
- [x] 5.4 Show the delete countdown and "Deleting…" with the overlay, and the not-confirmed notice; verify with `StatusScreenTest` (scan name and seconds shown, overlay blocks taps, Cancel sends the action)

## 5a. Pages and search

- [x] 5a.1 Read the whole list (all `scans.list` answers), show 10 scans a page with Previous / Next, and filter by a search field; replaces "Show more"; verify with `ScansViewModelTest` (all answers read, three pages, search with case and spaces, search kept over a refresh) and `ScansCardTest` (search field, no-match line, page controls)

## 6. App wiring

- [x] 6.1 Create `ScannerScansImpl` and the use cases in `AppContainer`, pass them to the ViewModel; extend `StatusRoute`'s `BackHandler` to the delete countdown; verify with `./gradlew test assembleDebug :presentation:lintDebug`

## 7. Docs and device

- [x] 7.1 Update `architecture.md` (port, impl, controller, shared overlay) and `docs/roadmap.md`; verify the texts match the code
- [ ] 7.2 Install on the phone; verify with an older scanner build that the card shows "This scanner cannot list scans" and nothing else changed
- [ ] 7.3 With the dev board's build, which lists the scan commands (the list was read on the phone on 2026-12-07): verify on the phone refresh, pages, search, rename, the delete countdown with Cancel and Back, and a real delete; record the result in `docs/roadmap.md` and under question 39
