# Spec Delta

## RENAMED Requirements

- FROM: `### Requirement: Scans card on the Device tab`
- TO: `### Requirement: Scans tab`

## REMOVED Requirements

### Requirement: Pages of ten scans
**Reason**: Replaced by a scrolling list moved by a slider.
**Migration**: See "A scrolling list of fixed height".

## ADDED Requirements

### Requirement: A scrolling list of fixed height
The Scans card SHALL list all scans to be shown (all scans, or the search result) in one list.
The list area SHALL be as tall as the rows it shows, and at most five scan rows tall. A
vertical slider, as tall as the list area, SHALL always be shown at its right edge. Its
thumb size SHALL show what part of the list is visible, and its position SHALL show where.
Dragging the thumb, or a swipe over the list, SHALL move the list. Once the list is at its
end, a swipe SHALL go on to scroll the status screen. The card SHALL show no page controls.

#### Scenario: Twenty-five scans
- **WHEN** the scanner holds 25 scans
- **THEN** the list area is five rows tall, shows the newest scans on top, and the slider's thumb is at the top

#### Scenario: Dragging the slider
- **WHEN** the user drags the slider's thumb to the bottom
- **THEN** the list shows the oldest scans, and the rest of the status screen does not move

#### Scenario: A swipe over the list
- **WHEN** the user swipes upward over the list and it is not at its end
- **THEN** the list moves and the status screen does not

#### Scenario: Five scans or fewer
- **WHEN** 5 scans or fewer are to be shown
- **THEN** all are shown, the list area is only as tall as they are, and the slider's thumb fills its track

#### Scenario: The list gets shorter
- **WHEN** the list is scrolled to the end and a delete or a refresh makes it shorter
- **THEN** the list shows its new end

### Requirement: Selecting a scan
A tap on a scan row, outside its Rename and Delete buttons, SHALL select that scan, and the
selected row SHALL be highlighted. Exactly one listed scan SHALL be selected while the scanner
holds scans. Until the user selects one, the newest scan SHALL be selected. When the selected
scan is renamed, it SHALL stay selected under its new name. When it is deleted or no longer on
the scanner, the newest scan SHALL be selected. A search that hides the selected scan SHALL
NOT change the selection.

#### Scenario: Default selection
- **WHEN** the Scans card shows the scanner's scans for the first time on this connection
- **THEN** the newest scan is highlighted as selected

#### Scenario: Selecting an older scan
- **WHEN** the user taps the row "barn north"
- **THEN** "barn north" is highlighted, and no other row is

#### Scenario: The selected scan is deleted
- **WHEN** the selected scan is deleted
- **THEN** the newest scan is selected

### Requirement: The selected scan's summary
The Summary card SHALL show the recording summary of the selected scan, with the scan's name in
its title. The app SHALL read that summary from the scanner when the selection changes, but only
when the scanner's `hello` lists the command for it. While it is read, the card SHALL say so.
When the scan has no summary, the card SHALL say that this scan has no summary. When the selected scan is
being recorded, the card SHALL say that its summary comes when the recording is saved. When
the read fails, the card SHALL say so and offer to read it again.

#### Scenario: An older scan's summary
- **WHEN** the user selects "barn north" and the scanner answers its summary
- **THEN** the Summary card's title names "barn north" and shows that scan's summary as "What the summary shows" describes

#### Scenario: The scan being recorded
- **WHEN** the selected scan is being recorded
- **THEN** the Summary card says the summary comes when the recording is saved, and nothing is read

#### Scenario: A scan without a summary
- **WHEN** the scanner answers that the selected scan has no summary
- **THEN** the Summary card says that this scan has no summary

### Requirement: What the summary shows
The Summary card SHALL show what a surveyor needs to judge the scan: the scanner's decision as
its readable text, and every warning and error that was raised during the recording, blind
passages included. They SHALL be listed in the order they were raised, each with its time in the
recording (m:ss) and its readable text, and errors SHALL be marked as errors. A blind passage
SHALL show its start and its end, or that it lasted to the end of the recording. When none was
raised, the card SHALL say that the recording had no warnings or errors. The card SHALL NOT show
the IMU mode, the IMU sample counts or the lost-sample count. Those are for debugging, and the
scanner's log keeps them. When the scanner says the scan was made before it kept warnings per
scan, the card SHALL say that this scan's warnings and errors are not known, and SHALL still list
the blind passages it has. When the scanner cut the list short, the card SHALL say how many more
were raised.

#### Scenario: An older scan
- **WHEN** the scanner answers that it did not keep this scan's warnings
- **THEN** the card shows the decision, any blind passages, and says that this scan's warnings and errors are not known

#### Scenario: A list cut short
- **WHEN** the scanner answers 120 events and says 40 more were left out
- **THEN** the card lists the 120 and says that 40 more were raised

#### Scenario: A scan with a warning and a blind passage
- **WHEN** the selected scan had "The USB drive is slow" at 0:40 and a blind passage from 1:12 to 1:30
- **THEN** the card shows the decision, then "0:40 The USB drive is slow" and "1:12–1:30 Blind passage", in that order

#### Scenario: A clean scan
- **WHEN** the selected scan had no warning or error
- **THEN** the card shows the decision and says the recording had no warnings or errors

#### Scenario: No technical counts
- **WHEN** any summary is shown
- **THEN** the IMU mode, IMU in/out and lost samples are not on the card

### Requirement: A scanner without the summary command
While the scanner's `hello` does not list the command for one scan's summary, the Summary card
SHALL show the last recording's summary as `status.get` reports it, titled as the last recording,
with the warnings `status.get` lists for that recording (without times or blind passages,
which `status.get` does not give).
When a scan other than the newest is selected, the card SHALL also say that this scanner cannot
show the summary of other scans. Nothing SHALL be sent for the selection.

#### Scenario: Older scanner, older scan selected
- **WHEN** the scanner does not list the command and the user selects an older scan
- **THEN** the Summary card still shows the last recording's summary and says this scanner cannot show other scans' summaries

## MODIFIED Requirements

### Requirement: Scans tab
The status screen SHALL have a **Scans** tab between Device and Info. It SHALL show the **Scans**
card, and under it the **Summary** card of the selected scan, while the scanner is connected and has
answered `hello` with a compatible protocol. The card SHALL list the scan folders of the scanner's
recording directory, newest first, each with its name and, when the scanner reports them, its
date and its size. The Device tab SHALL NOT show the Scans or Summary card.

#### Scenario: A scanner with scans
- **WHEN** the scanner is connected, lists the scan commands, and holds three scans
- **THEN** the Scans tab shows the three scans, the newest on top, each with its name

#### Scenario: No scans
- **WHEN** the scanner holds no scan
- **THEN** the Scans card says that there are no scans yet

#### Scenario: Many scans
- **WHEN** the scanner holds more scans than one answer carries
- **THEN** the app reads all answers and the card works on the whole list

#### Scenario: Not connected
- **WHEN** the connection is not live, or `hello` is not answered yet
- **THEN** the Scans tab shows no Scans card and says that the scans are shown while the scanner is connected

### Requirement: Searching the scans
While the scanner holds at least one scan, the Scans card SHALL show a search field in its
header, between the title and the refresh button. The card
SHALL then list only the scans whose name contains the text typed, ignoring upper and lower case
and spaces at the ends of the text, across all scans. A change of the text SHALL scroll the
list to its top. When no scan matches, the card SHALL say so. The text SHALL stay when the list
is read again.

#### Scenario: A search
- **WHEN** the user types "barn" and the scanner holds "Barn north" among 25 other scans
- **THEN** the card lists only "Barn north", without a slider

#### Scenario: No match
- **WHEN** the text matches no scan
- **THEN** the card says that no scan matches, and still shows the search field

#### Scenario: Clearing the search
- **WHEN** the user empties the search field
- **THEN** the card lists all scans again, scrolled to the top
