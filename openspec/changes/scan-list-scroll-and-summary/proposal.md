# Proposal

## Why

The Scans card pages through scans ten at a time, and the Summary card below it only ever shows
the last recording's summary. The user wants to move through the scans with a vertical slider
inside a card of fixed height, and to see the summary of whichever scan they pick, so an older
scan can be checked without making a new recording.

## What Changes

- **BREAKING (UI):** the Scans card loses its pages (Previous, Next, "Page 1 of 3"). It shows
  the whole matching list in an area at most five rows tall. A vertical slider (a scrollbar
  thumb) at its right edge, or a swipe over the list, moves the list; at the list's end a swipe
  scrolls the status screen.
- The card is shorter when fewer scans fit; it never grows past the height of five rows.
- A tap on a scan selects it, and the selected row is highlighted. The newest scan is selected
  until the user picks another one, so by default the card below shows what it shows today.
- The Summary card shows the **selected scan's** summary, with the scan's name in its title.
- The summary shows what a surveyor needs: the scanner's decision, and every warning and error
  raised during that recording (blind passages included), each with its time in the
  recording. The technical counts (IMU mode, IMU in/out, lost samples) leave the card. They
  matter only for debugging, and the scanner's log keeps them.
- A new scanner command reads one scan's summary, with that scan's warnings and errors. It is proposed to dLidar as open question 40,
  in `docs/protocol-open-questions.md`, before the app depends on it.
- A scanner without that command keeps today's behavior: the Summary card shows the last
  recording's summary. When another scan is selected, a line says that this scanner cannot
  show the summary of other scans; the line is visible, not hidden.

## Capabilities

### New Capabilities
<!-- none -->

### Modified Capabilities
- `scan-list`: "Pages of ten scans" is replaced by a scrolling list of fixed maximum height,
  moved by a slider. "Searching the scans" no longer speaks of pages. New requirements cover
  selecting a scan and showing the selected scan's summary.

## Impact

- `presentation`: `ScansCard`, `ScansUi`, `ScansController` (paging goes, selection comes),
  `StatusScreen` (Summary card), strings, and the presentation tests.
- `domain`: a use case and port method to read one scan's summary. The `RecordingSummary`
  model is reused.
- `data/scanner`: the new command (gated by `hello`), its DTO and mapping, and the fake
  scanner in `testing`.
- `docs/protocol-open-questions.md`: new question 40. The dLidar session must answer it before
  the data part can be finished. The UI part (slider, selection) does not wait for it.
