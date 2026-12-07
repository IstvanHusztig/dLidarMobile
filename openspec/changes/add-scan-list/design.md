## Context

- **The protocol has no scan commands.** The scanner tells the phone only the running
  recording (`status.get`, `state`/`progress` events, with `location`, the recording directory)
  and the last recording's summary. Nothing lists, renames or deletes scan folders.
- **Optional features are gated on `hello`.** `SessionHandshake` turns the command list into
  `ScannerInput.FeaturesKnown`, the reducer into `ScannerSnapshot.can…` flags (`canShutDown`
  was the last one added).
- **Feature ports sit beside the repository.** `ScannerWifiImpl`, `ScannerLogImpl` and
  `ScannerPowerImpl` implement a domain port over `LiveSessionSource` with the same pre-checks
  (incompatible protocol, not connected, not supported).
- **BLE answers must stay small.** A message travels in pieces of at most 512 bytes; `log.get`
  is paged with an opaque cursor for that reason. A scan list needs the same.
- **A countdown overlay exists.** `StatusViewModel` owns Shutdown's 5-second countdown;
  `StatusScreen` draws `ShutdownOverlay` (scrim that takes all input, card with seconds and
  Cancel); `StatusRoute` in `:app` handles Back.
- **User rule:** a requested control is shown disabled, not hidden, when the scanner cannot do
  it.

## Goals / Non-Goals

**Goals:**
- List, rename and delete scans from the Device tab, with the delete behind a 5-second
  countdown that looks and behaves like Shutdown's.
- Keep the feature a separate slice: new port, new use cases, new card; no change to the
  repository interface.
- Work unchanged with scanners that do not have the commands.

**Non-Goals:**
- Downloading, previewing or opening a scan on the phone.
- Deleting several scans at once; sorting or searching.
- Undo for delete.
- Changing the recording directory or the name the scanner gives a new scan.

## Decisions

### 1. The commands (question 39)

Proposed by the app; the scanner side made them binding as proposed on 2026-12-07 (commit
9272c5a). Its additions are recorded under question 39.

- `scans.list {before, limit}` → `{"scans":[{"name","modified","bytes","recording"}], "more":
  "<cursor>" | null}`. Newest first. `before` is the opaque cursor of an earlier answer;
  `limit` 1 to 50, app default 20. `modified` (seconds since epoch), `bytes` and `recording`
  are optional; the app shows what it gets.
- `scans.rename {name, new_name}` → `{}`. Errors: `not_found`, `exists`, `bad_request` (name
  not allowed), `busy` (the scan is being recorded).
- `scans.delete {name}` → `{}` once the folder is gone. Errors: `not_found`, `busy`.
- All three listed in `hello` separately; protocol stays 1; the bond is required.
- The scanner must refuse any name that leaves the recording directory (`/`, `..`); the app's
  own check is for the user's convenience, not for safety.
- Name rule (changed on the user's request after the contract was binding, sent to the scanner
  side for confirmation): everything Linux takes as a folder name, that is 1 to 255 UTF-8
  bytes without `/`; sent in NFC without spaces at the ends. Two exceptions the app keeps: no
  control characters, and no leading dot, because the scanner does not list such folders.
  Trade-off: names with `: * ? " < > | \` cannot be copied to a Windows PC unchanged;
  accepted by the user, because dMapper's future downloader will sanitize names.

The scanner lists every folder of the recording directory whose name does not start with `.`,
newest first by `modified`; its name rule for a rename is the app's rule, and `busy` comes only
for the scan being recorded or saved.

*Alternatives:* one unpaged list (breaks with many scans over BLE); identifying a scan by an
id instead of its name (a folder has no stable id; the name is what the user sees); a
`result` event after a slow delete (kept as an open question: the app's request timeout must
cover the delete).

### 2. Domain: model `Scan`, port `ScannerScans`

```kotlin
data class Scan(val name: String, val modified: Instant?, val bytes: Long?, val recording: Boolean)
data class ScanPage(val scans: List<Scan>, val more: String?)

interface ScannerScans {
    suspend fun list(before: String? = null): Outcome<ScanPage>
    suspend fun rename(name: String, newName: String): Outcome<Unit>
    suspend fun delete(name: String): Outcome<Unit>
}
```

Use cases `ListScans`, `RenameScan`, `DeleteScan`. The name rule lives in the domain as
`ScanName.check(candidate, others): ScanNameProblem?` (empty, too long, bad characters, same,
exists), used by `RenameScan` and by the dialog, so the rule is tested without Compose.
`ScannerSnapshot` gains `canListScans`, `canRenameScans`, `canDeleteScans`.

No new `DomainError` case: `not_found`, `exists` and `bad_request` arrive as the existing
`Remote(code, message)`, and the rename dialog shows one text for every refusal.

*Alternative:* methods on `ScannerRepository` (rejected as for Wi-Fi, log and power: the
repository interface stays small, ISP).

### 3. Data: `ScannerScansImpl`

`ScanCommands.kt` (`ScansListCommand`, `ScansRenameCommand`, `ScansDeleteCommand`), DTOs in
`Dtos.kt`, `ScanMappers.kt`, `scans/ScannerScansImpl.kt` over `LiveSessionSource` with the
usual pre-checks. `FeaturesKnown` gains the three flags; the reducer resets them on a new
connection.

### 4. Presentation state

`StatusUiState` gains `scans: ScansUi?` (null: card not shown):

```kotlin
data class ScansUi(
    val supported: Boolean,           // hello lists scans.list
    val items: List<ScanRow>,         // the page shown: name, date, size, recording, canRename, canDelete
    val query: String, val hasScans: Boolean, val page: Int, val pageCount: Int,
    val loading: Boolean,
    val readFailed: Boolean,
    val rename: RenameUi?,            // open dialog: scan, text, problem, sending, failed
    val delete: DeleteStep?,          // Countdown(name, secondsLeft) | Sending(name)
    val deleteNotConfirmed: String?,  // scan name for the notice
)
```

Actions (`ScanAction`, a `StatusAction`): `Refresh`, `QueryChanged(text)`, `NextPage`, `PreviousPage`,
`StartRename(name)`, `RenameTextChanged(text)`,
`ConfirmRename`, `CancelRename`, `DeleteScan(name)`, `CancelDeleteScan`.

To keep `StatusViewModel` from growing further, the scan logic goes into a plain class
`ScansController(scope, useCases, observeScanner)` in `presentation/status`, owned by the
ViewModel, exposing `StateFlow<ScansUi?>` and `onAction`. The ViewModel combines its flow into
the state and forwards the scan actions.

- List reads: on `canListScans` turning true, on every change of the recording state (a
  recording that starts adds a scan, one that ends frees it), after a rename or delete
  answer (also a failed rename, whose answer may be lost), on `Refresh`. A new read replaces the
  list once it is complete. A read that is still running when a new one
  starts is cancelled.
- Delete countdown: same loop as Shutdown's (`COUNTDOWN_SECONDS = 5`, shared constant). It is
  cancelled when the connection is no longer live. A delete does not start while
  `shutdown != null`, and Shutdown does not start while a delete step or rename send is under
  way.
- `Disconnect` resets the controller.

### 5. Screen

- `ScansCard` under `RecordingCard` on the Device tab: title "Scans" with the refresh button
  (as on the Recording card); then the rows. A row: name (one line, ellipsis), under it date
  and size in the small style, at the end two icon buttons, Rename (pencil) and Delete (bin,
  error colour), each with a content description naming the scan. Vector drawables are added
  to `presentation/res/drawable` (no icon library in the project).
- The Device tab already scrolls; the card is a plain `Column` of at most 10 rows, not a
  nested lazy list. In the header, between the title and the refresh button, a slim search
  field (a `BasicTextField`, 36 dp high, asked for by the user); under the rows, when there is more than one
  page, Previous, "Page 1 of 3" and Next.
- Pages and search (asked for by the user after the first build) work on the whole list, so
  the controller reads every `scans.list` answer (50 scans each, at most 40 requests) before
  it shows a list, and pages and filters in memory. The scanner's command needs no filter.
  *Alternative:* a `filter` argument on `scans.list` and one answer per shown page (fewer
  bytes for huge lists, but a request per keystroke over BLE and a bigger scanner contract).
- Rename: a card on the same grayed-out overlay as the countdown (`OverlayCard`), with an
  `OutlinedTextField` (single line, pre-filled), the problem as supporting text, Save and
  Cancel. Not an `AlertDialog`: a dialog window never became idle in the Robolectric Compose
  tests, and the overlay looks the same as the delete countdown. Back closes it (`StatusRoute`).
- Overlay: `ShutdownOverlay` becomes `CountdownOverlay(title, seconds, onCancel)` plus the
  step-specific texts, used for both. For a delete: "Deleting <name> in", the seconds, Cancel;
  then "Deleting…". The scaffold gets `clearAndSetSemantics` while either overlay shows.
- `StatusRoute`'s `BackHandler` also covers the delete countdown (Back cancels; while sending
  it does nothing).
- Unsupported scanner: the card shows one line, "This scanner cannot list scans."

### 6. Fake scanner and tests

`FakeScanner` gets a `scans` list, the three commands with paging, the errors above, and a new
scan when a recording ends. `OLDER_COMMANDS` variants keep a scanner without them.
Tests: domain (`ScanName`, use cases), data (`ScansTest`: paging, errors, pre-checks),
presentation (`ScansViewModelTest`: reads, pages, search, rename, countdown, cancel, link drop,
not confirmed; `ScansCardTest`: card, disabled states, rename card, overlay blocks input).

## Risks / Trade-offs

- [The scanner side may shape the commands differently, or not build them] → Gated on `hello`;
  shapes live in command objects and mappers; the card says when the scanner cannot list.
- [Delete cannot be undone] → 5-second countdown naming the scan; the scan being recorded is
  blocked on both sides.
- [A big scan takes long to delete and the request times out although it succeeds] → The
  notice says "may not have been deleted" and the list is read again, which shows the truth.
  Question 39 asks how long a delete takes.
- [The list is stale: a scan was removed on the Pi meanwhile] → `not_found` is shown and the
  list is read again.
- [The app's name rule is stricter or looser than the scanner's] → The scanner is the
  authority; its `bad_request` is shown on the rename card. The rule is under question 39.
- [`StatusScreen.kt` and the ViewModel grow] → `ScansController`, and the card and dialog in
  their own file `ScansCard.kt`.

## Migration Plan

No data or settings change. Older scanners show the card with its one line. Rollback is
reverting the change.

## Open Questions

For the scanner side (question 39):

- Are the command names, arguments and answers acceptable? Is paging by cursor right?
- Which names are allowed (characters, length)? Does a rename affect files inside the folder
  that carry the scan's name?
- Can `modified`, `bytes` and `recording` be reported cheaply?
- How long can a delete take, and is the answer sent after the folder is gone?
- What does the scanner list: every folder in the recording directory, or only ones it
  recognises as scans?
