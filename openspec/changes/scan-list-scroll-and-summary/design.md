# Design

## Context

- The status screen is one `LazyColumn`. The Scans card is one of its items. `ScansController`
  keeps the whole matching list and cuts it into pages of `PAGE_SIZE = 10`. `ScansUi` carries
  `page` and `pageCount`.
- The Summary card shows `ScannerSnapshot.lastSummary`, which comes from `status.get` and the
  `summary` event. The protocol has no way to read the summary of any other scan.
- Rows are about one touch target tall (two text lines plus 48 dp icon buttons), but font
  scaling can make them taller.

## Goals / Non-Goals

**Goals:**
- A list area at most five rows tall, moved by a swipe or a slider, inside a screen that
  keeps scrolling by swipe.
- The selection lives in the controller, and the summary follows it.

**Non-Goals:**
- Reading the list lazily as the user scrolls. The app still reads the whole list, as today.
- Showing several summaries at once, or comparing scans.
- Changing what a summary contains.

## Decisions

1. **The list scrolls by swipe and by the slider; the area never changes height.** The rows
   sit in a `Column` with `verticalScroll(state)`, inside the screen's `LazyColumn`. Nested
   scrolling moves the list first and the screen once the list is at its end. (A first build
   disabled the swipe, which made the screen feel blocked; the user wants the list to scroll and
   the box to stay the same size.)
2. **The height comes from a measured row.** The first row's height is measured with
   `onSizeChanged`, and the area is at most `5 × row + 4 dividers` tall (`heightIn(max = …)`), and the slider takes the viewport height.
   The cap follows font scaling. *Alternative:* a fixed dp constant. Rejected: large fonts would
   show fewer than five rows.
3. **The slider is our own composable.** Material 3 for Compose has no scrollbar. A thin track
   with a thumb takes `draggable(Orientation.Vertical)`. A drag of Δ px moves the list by
   `Δ × contentHeight / viewportHeight`. The thumb's touch area is at least 48 dp tall and
   24 dp wide; it is drawn 6 dp wide. For TalkBack it carries `progressBarRangeInfo` and a
   `setProgress` action, and the list keeps `scrollBy` semantics.
4. **The selection is a name in `ScansController`.** `selected: String?`, where null means the
   newest. A rename answered with success moves it to the new name. When the selected name is
   no longer in the list (deleted or gone), it falls back to null. A search does not touch it.
   `ScanRow` gets `selected: Boolean`.
5. **One scan's summary comes from a new command (open question 40).** Proposed:
   `scans.summary {name}` answers `{"summary": {imu_mode, decision, imu_in, imu_out, lost_samples} | null,
   "events": [{"t", "level": "warning"|"error", "kind", "text", "passage"?}]}`, with errors
   `not_found` and `busy` (the scan is being recorded). The scanner's answer (question 40) adds
   `events_recorded: bool` (false for scans made before format 6) and `truncated: <n left>`
   (16 KiB cap, events kept in the order raised). Paging is not used: the card shows the count
   left out. Also from the answer: a blind passage with no end (power loss) has
   `passage.duration` null, shown as "from m:ss, end unknown". A warning raised before the first
   point has `t` null, shown without a time. A name outside the output directory answers
   `bad_request`. dLidar's change: scans-summary (branch feature/scans-summary, 3426ff9). `events` holds the warnings and errors
   raised during that recording, in order: `t` is in recording seconds, and blind passages carry
   their `passage` object (`since`, `duration`, `note`). The app ignores the technical summary
   fields on screen but keeps them in the domain model, because the existing `summary` event
   and `status.get` carry them too. The command is listed in
   `hello` on its own, and the protocol stays 1. *Alternative:* a `summary` field on each
   `scans.list` entry. Rejected: it adds about 100 bytes per scan to every list answer over BLE,
   for summaries that are rarely looked at.
6. **Answers are cached per connection.** A saved scan's summary does not change, so the
   controller keeps `name → summary` until the link drops or a rename or delete touches that
   name. Moving the selection back and forth sends nothing new.
7. **The Summary card's state is a sealed type in `ScansUi`:**
   `LastRecording(summary, otherSelected)` (the scanner lacks the command), `Reading`,
   `Shown(name, summary)`, `NoSummary(name)`, `BeingRecorded(name)`, `Failed(name)`.
   `StatusScreen` renders it in place of today's `SummaryCard(state.summary)`.
   `domain` gets `ScannerScans.summary(name): Outcome<RecordingSummary?>` and a `ReadScanSummary`
   use case. `data` adds the DTO, the call and the `hello` flag (`canReadScanSummary`).

8. **The card shows the decision and the events, nothing technical.** A new `ScanReport`
   (`summary`, `events: List<ScanEvent>`) in `domain`. Each `ScanEvent` has its time, its level,
   its text and, for a blind passage, its start and end. The card formats a blind passage as
   "m:ss–m:ss Blind passage", or "from m:ss to the end". The IMU fields stay out of the UI.

## Risks / Trade-offs

- [The scanner may keep no per-scan warning list] → Question 40 asks for it explicitly. If it
  answers no, the card shows the decision only, plus a visible line that this scanner keeps no
  warnings per scan.

- [dLidar may not keep a summary per scan, or may answer with another shape] → The UI part
  (slider, selection) is grouped first and does not depend on it. Until the answer arrives, the
  data tasks wait, and the "scanner without the command" path is the shipped behavior.
- [A swipe that starts on the list no longer moves the list, which can surprise users] → The
  user asked for this. The visible slider is the cue.
- [A slider that is hard to grab while walking] → The touch area is larger than the drawn thumb
  (Decision 3).
