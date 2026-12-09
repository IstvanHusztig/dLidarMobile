# Spec Delta

## MODIFIED Requirements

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
