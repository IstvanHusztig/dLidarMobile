# Tasks

## 1. Protocol question

- [x] 1.1 Add open question 40 (one scan's summary with its warnings and errors: `scans.summary {name}`, answer with `events`, errors, `hello` listing) to `docs/protocol-open-questions.md`, in the style of question 39; verify: the entry is present and names the open points (does the scanner keep a summary per scan, and is the shape acceptable)
- [x] 1.2 With the user's agreement, send question 40 to the dLidar session, and record its answer in the same entry; verify: the entry carries a "Scanner answer" line

## 2. Scrolling list in place of pages

- [x] 2.1 Remove `page`/`pageCount`, `NextPage`/`PreviousPage`, `PAGE_SIZE` and the page strings; `ScansUi.items` becomes the whole matching list; verify: `ScansController` tests updated, and none refer to pages
- [x] 2.2 Build the list area: rows in a `verticalScroll` moved by swipe, as tall as its rows and capped at six measured rows; a new search scrolls it to the top; verify: a Robolectric test with 25 scans finds the 1st row displayed and the 7th not, and one with 3 scans is under four rows tall
- [x] 2.3 No scrollbar (a slider was built, then removed on the user's request); verify: a Robolectric test finds no slider and a swipe over the list scrolls it and back
- [x] 2.4 Update `openspec`-tracked docs that describe paging (roadmap, how-the-app-works if it mentions pages); verify: `grep -ri "page 1 of"` finds nothing outside the archive

## 3. Selection

- [x] 3.1 Add the selection to `ScansController` and `ScanRow.selected`: newest by default, follows a rename, falls back on delete, kept across a search; verify: controller tests for each of these
- [x] 3.2 Tap on a row selects it, and the selected row is highlighted (outside Rename and Delete); verify: a Robolectric test taps a row and sees the selected state in semantics

## 4. Selected scan's summary

Built against dLidar branch feature/livox-diagnostics (scans-summary cf40d39), contract docs/phone-protocol.md there; the dev board runs it. A scanner without the command keeps the interim card: the decision of the last recording, and the "other scans" line.

- [x] 4.1 Domain: `ScanReport` and `ScanEvent`, `ScannerScans.summary(name)` and the `ReadScanSummary` use case; verify: it compiles, and a domain test with a fake port passes
- [x] 4.2 Data: the `hello` flag, the `scans.summary` call, DTOs and mapping (`events` with levels and blind passages, `events_recorded`, `truncated`, `not_found`, `busy`, null summary), and support in `FakeScanner`; verify: `ScannerScansImpl` tests against the fake scanner for each answer
- [x] 4.3 Controller: the summary state (`LastRecording`, `Reading`, `Shown`, `NoSummary`, `BeingRecorded`, `Failed`), read on a selection change, cached per connection, cleared on a rename or delete of that name; verify: controller tests, including "no request for a scanner without the command" and "no second request when the selection returns"
- [x] 4.4 Summary card: the title names the selected scan, it shows the decision and the timed warnings and errors (blind passages as start–end, errors marked, "no warnings or errors" when empty), and no IMU mode, IMU counts or lost samples; each state has its text, Failed has a retry, and an older scanner gets the visible "cannot show other scans" line and status.get's warnings; verify: Robolectric tests for each state, including one that asserts the IMU fields are absent

## 5. Check on the phone

- [ ] 5.1 Install on the phone against the dev board: a swipe scrolls a list of more than six scans, selecting a scan changes the summary to that scan's decision and timed warnings and errors; verify: the user confirms on the device
