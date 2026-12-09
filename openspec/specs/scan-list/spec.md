# scan-list Specification

## Purpose
Lets the user see the scans stored on the scanner from the app's status screen, rename a scan,
and delete a scan after a short countdown that can be cancelled.

## Requirements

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

### Requirement: A scanner without the scan commands
While the connected scanner's `hello` does not list `scans.list`, the Scans card SHALL be shown
with a line saying that this scanner cannot list scans, and no scan command SHALL be sent.
While `hello` lists `scans.list` but not `scans.rename` or `scans.delete`, the list SHALL be
shown and the missing action SHALL be shown disabled.

#### Scenario: An older scanner
- **WHEN** the scanner is connected and its `hello` does not list `scans.list`
- **THEN** the Scans card shows "This scanner cannot list scans" and nothing is sent

#### Scenario: Listing only
- **WHEN** `hello` lists `scans.list` but not `scans.delete`
- **THEN** the scans are listed and every Delete is shown disabled

### Requirement: Keeping the list up to date
The app SHALL read the list when the scanner connects, when the recording state changes, after
a rename or a delete was answered, and when the user presses the card's refresh button. While the list is
read and no list is shown yet, the card SHALL show that it is loading. When the read fails, the card SHALL say so, keep
the last list it has, and offer the refresh button.

#### Scenario: A recording ends
- **WHEN** the recording state changes from finalizing to idle
- **THEN** the list is read again and shows the new scan

#### Scenario: Refresh
- **WHEN** the user presses the refresh button of the Scans card
- **THEN** the list is read again from the start

#### Scenario: Reading fails
- **WHEN** the scanner does not answer `scans.list` in time
- **THEN** the card says the scans could not be read, still shows the list it had, and the refresh button reads it again

### Requirement: Renaming a scan
Each scan SHALL offer **Rename**. Rename SHALL open a card over the grayed-out screen, here called the dialog, holding the current name. The app
SHALL accept every name that Linux takes as a folder name, with two exceptions: a new name is
accepted only when it is not empty, differs from the current name, is at most 255 bytes (UTF-8)
long, contains no `/` and no control character, does not start with `.` (the scanner does not
list such folders), and is not the name of another scan. Names are compared and sent in Unicode
normal form NFC and without spaces at their ends; otherwise the
dialog SHALL say what is wrong and SHALL NOT send anything. On Save the app SHALL send one
rename request; on success the dialog closes and the list shows the new name.

#### Scenario: A valid new name
- **WHEN** the user renames "scan_2026-12-07_10-15" to "barn north" and presses Save
- **THEN** one rename request is sent, the dialog closes, and the list shows "barn north"

#### Scenario: A name with other letters and signs
- **WHEN** the user renames a scan to "szelek bejárat 50m", "納屋" or "north: 50% (2)" and presses Save
- **THEN** the rename request is sent with that name

#### Scenario: An invalid name
- **WHEN** the user enters "a/b", ".hidden" or an empty name
- **THEN** the dialog says the name is not allowed, Save is disabled, and nothing is sent

#### Scenario: A name that exists
- **WHEN** the user enters the name of another listed scan
- **THEN** the dialog says a scan with this name exists, and nothing is sent

#### Scenario: The scanner refuses
- **WHEN** the scanner answers the rename request with an error
- **THEN** the dialog stays open with the entered name and says the scan was not renamed

#### Scenario: Cancel
- **WHEN** the user presses Cancel in the dialog, or uses Back
- **THEN** the dialog closes and nothing is sent

### Requirement: Countdown before deleting a scan
Each scan SHALL offer **Delete**. Pressing Delete SHALL start a countdown of 5 seconds and SHALL
NOT send anything to the scanner yet. During the countdown the whole status screen, its top bar
included, SHALL be grayed out and SHALL take no input; on top of it the app SHALL show the name
of the scan, the remaining whole seconds, counting 5, 4, 3, 2, 1, and a **Cancel** button. The
Cancel button and the system Back action SHALL stop the countdown without sending anything.
The countdown SHALL stop by itself, without sending, when the connection is no longer live.
The countdown SHALL continue across a screen rotation.

#### Scenario: Pressing Delete
- **WHEN** the user presses Delete on the scan "barn north"
- **THEN** the screen is grayed out, "barn north", "5" seconds remaining and Cancel are shown, and no request is sent

#### Scenario: Cancel
- **WHEN** the user presses Cancel, or uses Back, during the countdown
- **THEN** the overlay disappears, the scan is still listed and no delete request is sent

#### Scenario: The grayed-out screen takes no input
- **WHEN** the countdown is shown and the user taps where another scan's Delete, a tab or Shutdown is
- **THEN** nothing happens

#### Scenario: The connection drops
- **WHEN** the link drops during the countdown
- **THEN** the countdown stops, the overlay disappears and no delete request is sent, also not after a reconnect

### Requirement: Deleting the scan
When the countdown reaches zero the app SHALL send exactly one delete request for that scan.
Until the answer or a failure arrives, the screen SHALL stay grayed out, SHALL show that the scan
is being deleted and SHALL offer no Cancel. On success the overlay SHALL disappear and the scan
SHALL no longer be listed. On an error answer, no answer in time, or a lost link, the overlay
SHALL disappear and a notice SHALL say that the scan may not have been deleted; the list is
read again when the connection is live.

#### Scenario: The countdown ends
- **WHEN** 5 seconds have passed without a cancel
- **THEN** one delete request for that scan is sent and the overlay shows "Deleting…" without a Cancel button

#### Scenario: Deleted
- **WHEN** the scanner answers the delete request with success
- **THEN** the overlay disappears and the scan is no longer in the list

#### Scenario: Not confirmed
- **WHEN** the scanner answers with an error, or no answer arrives in time
- **THEN** the overlay disappears, a notice names the scan and says it may not have been deleted, and the list is read again

### Requirement: The scan that is being recorded
While a recording is preparing, running or being saved, Rename and Delete of the scan that the
scanner marks as being recorded SHALL be shown disabled. The other scans stay usable.

#### Scenario: Recording
- **WHEN** a recording runs and the list marks its scan as being recorded
- **THEN** that scan is listed with a "recording" mark, its Rename and Delete are disabled, and the other scans' are enabled

#### Scenario: A recording starts during a delete countdown for another scan
- **WHEN** a recording starts while the countdown for an older scan runs
- **THEN** the countdown goes on

### Requirement: One action at a time
While a rename request, a delete countdown or a delete request is under way, the app SHALL NOT
start another rename or delete, and SHALL NOT start a shutdown countdown; a shutdown countdown
SHALL likewise block rename and delete.

#### Scenario: Shutdown during a delete countdown
- **WHEN** a delete countdown is shown
- **THEN** Shutdown cannot be pressed, because the grayed-out screen takes no input

### Requirement: A scrolling list of fixed height
The Scans card SHALL list all scans to be shown (all scans, or the search result) in one list.
The list area SHALL be as tall as the rows it shows, and at most six scan rows tall. When more
scans are shown, a swipe over the list SHALL scroll it; once the list is at its end, a swipe
SHALL go on to scroll the status screen. The card SHALL show no scrollbar and no page controls.

#### Scenario: Twenty-five scans
- **WHEN** the scanner holds 25 scans
- **THEN** the list area is six rows tall, shows the newest scans on top, and has no scrollbar

#### Scenario: A swipe over the list
- **WHEN** the user swipes upward over the list and it is not at its end
- **THEN** the list moves and the status screen does not

#### Scenario: Six scans or fewer
- **WHEN** 6 scans or fewer are to be shown
- **THEN** all are shown and the list area is only as tall as they are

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
