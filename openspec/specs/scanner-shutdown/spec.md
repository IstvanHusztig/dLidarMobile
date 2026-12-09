# scanner-shutdown Specification

## Purpose
Lets the user shut the scanner (a Raspberry Pi) down cleanly from the app's status screen, with a
short countdown that can be cancelled, so the scanner is not turned off by cutting its power.

## Requirements

### Requirement: Shutdown button on the status screen
The Device tab SHALL end with a **Shutdown** button and a **Disconnect** button side by side,
Shutdown on the left. Both SHALL be filled buttons with the look of Start recording and Stop
recording, each in its own colour. The other tabs and the top bar SHALL show neither. Shutdown
SHALL be shown while the scanner is connected and has answered `hello` with a compatible
protocol. Otherwise it SHALL NOT be shown.

#### Scenario: Connected to a compatible scanner
- **WHEN** the scanner is connected and has answered `hello` with a compatible protocol
- **THEN** the end of the Device tab shows Shutdown beside Disconnect, and the Scans, Info and Diagnostics tabs show neither

#### Scenario: Hello is not answered yet
- **WHEN** the link is up but the scanner has not answered `hello` yet
- **THEN** no Shutdown button is shown

#### Scenario: Not connected
- **WHEN** the connection is not live (connecting, waiting to retry, disconnected, refused or failed)
- **THEN** no Shutdown button is shown

#### Scenario: The app or the scanner must be updated
- **WHEN** the scanner is connected but the protocol versions do not match, or the scanner does not answer
- **THEN** no Shutdown button is shown

### Requirement: No shutdown on a scanner without the command
While the connected scanner's `hello` does not list `system.shutdown`, the Shutdown button SHALL
be shown disabled, and nothing SHALL be sent to such a scanner. While `hello` lists the command,
the button SHALL be enabled in every recording state, because the scanner saves a running
recording before it powers off.

#### Scenario: The scanner does not list the command
- **WHEN** the scanner is connected and its `hello` does not list `system.shutdown`
- **THEN** the Shutdown button is shown disabled, and pressing it does nothing

#### Scenario: The scanner lists the command
- **WHEN** the scanner is connected and its `hello` lists `system.shutdown`
- **THEN** the Shutdown button is enabled

#### Scenario: A recording runs
- **WHEN** the scanner lists the command and its recording state is preparing, recording or finalizing
- **THEN** the Shutdown button is enabled

### Requirement: Countdown before shutting down
Pressing Shutdown SHALL start a countdown of 5 seconds and SHALL NOT send anything to the
scanner yet. During the countdown the whole status screen, its top bar included, SHALL be grayed
out and SHALL take no input; on top of it the app SHALL show the remaining whole seconds, counting
5, 4, 3, 2, 1, and a **Cancel** button. The countdown SHALL continue across a screen rotation.

#### Scenario: Pressing Shutdown
- **WHEN** the user presses Shutdown
- **THEN** the status screen is grayed out, "5" seconds remaining and a Cancel button are shown, and no request is sent to the scanner

#### Scenario: The remaining time counts down
- **WHEN** 2 seconds have passed since Shutdown was pressed
- **THEN** the remaining time shows 3 seconds

#### Scenario: The grayed-out screen takes no input
- **WHEN** the countdown is shown and the user taps where Disconnect, a tab or Start recording is
- **THEN** nothing happens

#### Scenario: Rotation
- **WHEN** the phone is rotated during the countdown
- **THEN** the countdown goes on from the same remaining time

### Requirement: Cancelling the countdown
The Cancel button and the system Back action SHALL stop the countdown. The app SHALL then send no
shutdown request, remove the gray overlay and leave the connection as it is.

#### Scenario: Cancel
- **WHEN** the user presses Cancel during the countdown
- **THEN** the overlay disappears, the status screen works as before, the scanner stays connected and no shutdown request is sent

#### Scenario: Back
- **WHEN** the user uses the system Back action during the countdown
- **THEN** the countdown is cancelled as with Cancel, and the app stays on the status screen, connected

#### Scenario: Shutdown again after cancelling
- **WHEN** the user cancels and presses Shutdown again
- **THEN** a new countdown starts from 5 seconds

### Requirement: The countdown stops when the connection is lost
The countdown SHALL stop by itself, without sending a shutdown request, when the connection is no
longer live. A recording that starts SHALL NOT stop it.

#### Scenario: The connection drops during the countdown
- **WHEN** the link to the scanner drops during the countdown
- **THEN** the countdown stops, the overlay disappears and no shutdown request is sent, also not after a reconnect

#### Scenario: A recording starts during the countdown
- **WHEN** a recording starts during the countdown (for example by the scanner's button)
- **THEN** the countdown goes on, and the shutdown is sent when it ends

### Requirement: Sending the shutdown
When the countdown reaches zero the app SHALL send `system.shutdown` exactly once. Until the
answer or a failure arrives, the screen SHALL stay grayed out, SHALL show that the shutdown is
being sent and SHALL offer no Cancel.

#### Scenario: The countdown ends
- **WHEN** 5 seconds have passed without a cancel
- **THEN** one `system.shutdown` request is sent, and the overlay shows that the shutdown is being sent, without a Cancel button

#### Scenario: Back while sending
- **WHEN** the user uses the system Back action while the request is waiting for its answer
- **THEN** nothing happens

### Requirement: After the scanner accepts
When the scanner answers `system.shutdown` with success, the app SHALL stop the connection and
SHALL NOT try to reconnect. The grayed-out screen SHALL then say that the scanner is shutting
down, that a running recording is saved first, and that the power may be cut only when the
scanner's status light is off and the Pi's green light has stopped flashing; it SHALL offer **Close**. Close and the system Back action SHALL
open the connect screen.

#### Scenario: Accepted
- **WHEN** the scanner answers the shutdown request with success
- **THEN** the app closes the connection, does not reconnect, and shows "The scanner is shutting down" with the note about the recording and the two lights, and a Close button

#### Scenario: Close
- **WHEN** the user presses Close, or uses the system Back action, after an accepted shutdown
- **THEN** the connect screen is shown

#### Scenario: The link drops right after the answer
- **WHEN** the scanner accepts and its link drops while it powers off
- **THEN** the app shows no connection error and starts no reconnect

### Requirement: When the shutdown is not confirmed
When the shutdown request fails (an error answer, no answer in time, or the link lost before the
answer), the app SHALL remove the overlay, stay on the status screen and show a notice that the
shutdown was not confirmed and the scanner may still be on. The notice SHALL disappear when a new
countdown starts or the scanner connects again.

#### Scenario: The scanner answers with an error
- **WHEN** the scanner answers the shutdown request with an error
- **THEN** the overlay disappears and a notice says the shutdown was not confirmed and the scanner may still be on

#### Scenario: No answer
- **WHEN** no answer to the shutdown request arrives in time
- **THEN** the overlay disappears and the notice is shown

#### Scenario: The link drops before the answer
- **WHEN** the link drops after the request was sent and before its answer
- **THEN** the overlay disappears, the notice is shown, and the app reconnects as after any dropped link

#### Scenario: The notice goes away
- **WHEN** the notice is shown and the user presses Shutdown again
- **THEN** the notice disappears and a new countdown starts
