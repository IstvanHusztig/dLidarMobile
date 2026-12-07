## Why

The scans a scanner has recorded are folders in its recording directory (`PointCloudDump`). Today
the phone cannot see them: the app shows only the recording that runs now and the summary of the
last one. To tidy up a scanner in the field (give a scan a meaningful name, remove a failed one,
free space) the user needs a computer and a network connection to the Pi.

## What Changes

- A **Scans** card on the Device tab, directly under the Recording card, lists the scan folders
  in the scanner's recording directory, newest first, with each scan's name and, when the
  scanner reports them, its date and size.
- Each scan has **Rename** and **Delete**.
- Rename opens a dialog with the current name; the new name is checked on the phone, then sent.
- Delete starts a **5-second countdown** like the one for Shutdown: the whole status screen is
  grayed out and takes no input, the scan's name and the remaining seconds are shown with a
  **Cancel** button. Cancel (or Back) aborts and nothing is sent. When the countdown ends, the
  delete is sent.
- The scan that is being recorded now cannot be renamed or deleted.
- The list is read when the scanner connects, when a recording ends, after a rename or delete,
  and on demand with a refresh button.
- On a scanner whose `hello` does not list the scan commands, the card is shown with a line
  saying that this scanner cannot list scans, so the user sees that the function exists.
- **New protocol commands** `scans.list`, `scans.rename` and `scans.delete` (protocol stays 1),
  proposed to the scanner side as question 39 in `docs/protocol-open-questions.md`. The scanner
  side must build them before the feature works on a real scanner.
- The countdown overlay of Shutdown becomes a shared overlay used by both features; Shutdown's
  behaviour does not change.

## Capabilities

### New Capabilities

- `scan-list`: listing the scans stored on the scanner on the status screen, renaming a scan,
  and deleting a scan after a 5-second countdown that can be cancelled.

### Modified Capabilities

None. (`scanner-shutdown` is not yet archived to the main specs, and its requirements do not
change; only its overlay code is shared.)

## Impact

- **Protocol / scanner side:** three new commands listed in `hello`. Needs the scanner team's
  answer (question 39): names, arguments, paging, name rules, errors, and what a delete does to
  a scan that is open or being saved.
- **`:domain`:** new model `Scan`, new port `ScannerScans`, use cases for list, rename, delete;
  `ScannerSnapshot.canManageScans`.
- **`:data:scanner`:** command objects and DTOs, `ScannerScansImpl` over `LiveSessionSource`,
  `FeaturesKnown` gains the flag.
- **`:presentation`:** `StatusUiState`, `StatusViewModel`, `StatusScreen` (Scans card, rename
  dialog, shared countdown overlay), strings.
- **`:app`:** wiring in `AppContainer`, Back handling for the delete countdown in `StatusRoute`.
- **`:testing`:** `FakeScanner` plays the three commands.
- **Docs:** `architecture.md`, `docs/protocol-open-questions.md`, `docs/roadmap.md`.
- Deleting a scan cannot be undone; the countdown is the only confirmation.
