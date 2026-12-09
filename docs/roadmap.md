# Roadmap: dLidar Mobile

This is a proposal. The order after milestone 1 is the app team's suggestion, not part of the spec.
Each milestone names the scanner-side answers it needs (numbers refer to
[protocol-open-questions.md](protocol-open-questions.md)). Every milestone follows
[architecture.md](../architecture.md), ships with unit tests, and is reviewed before it is pushed to master.

| # | Milestone | Status |
|---|-----------|--------|
| 1 | BLE link, protocol v1, status screen | Done; link verified on device (echo service) |
| 2 | Real-server bring-up | Runs against the real server on the phone (hello, status.get, info.get, events); field tests of reconnect still open |
| 3 | Pairing and bonding | Fresh pairing verified on device: one dialog, bond before subscribing; failed pairing handled with the `pair.sh --forget` hint ([pairing.md](design/pairing.md)); the scanner's pairing button is coming |
| 4 | Recording control | Start and Stop verified on device against the real scanner without a lidar (start → preparing, stop → idle, sensor failure → error); a real recording is still to test |
| 5 | Wi-Fi setup | Verified on device against the real scanner: wrong password and a successful join (BLE stayed up); not found tested on the scanner side; joining another network (hotspot) not tested ([wifi-setup.md](design/wifi-setup.md)) |
| 6 | Logs and diagnostics | Verified on device against the real scanner: the Diagnostics tab pages through the whole log (3 pages, about 0.5 s each, to the start), the Warnings level, boot headers and Share; found and fixed on both sides: BLE pieces over 512 bytes were cut ([logs.md](design/logs.md)) |
| 7 | Release | Started: high-contrast light and dark themes with a switch, verified on device; the rest planned |

## 2. Real-server bring-up
- Run the app against the real dLidar service: `hello`, `status.get`, `info.get`, events.
- Field-test reconnect: out of range, scanner reboot, Bluetooth off, app in the background.
- Several scanners nearby: pick the right one (needs a way to tell them apart).
- Freeze the UUIDs with the scanner side.
- **Needs answers:** 1–15, 26–28, 30.

## 3. Pairing and bonding
- Bond via the scanner's pairing button (Just Works, about a 2-minute window).
- Remember the bonded scanner and reconnect to it; handle a lost or removed bond.
- **Needs answers:** 29, 33.

## 4. Recording control
- `recording.start` / `recording.stop` with results that arrive later (`op` events).
- Live progress, warnings, the end-of-recording summary.
- **Needs answers:** 16–18, 20–25, 31, 32.

## 5. Wi-Fi setup
- Send network credentials (`wpa2-psk`, `wpa3-sae`, `open`), show the result.
- Never log or store passwords in plain text.
- **Needs answers:** 34.

## 6. Logs and diagnostics
- `log.get` with paging; share the logs from the app.
- Keep the Link test screen in debug builds only.
- **Needs answers:** 35.
- **Done (2026-11-04):** the status screen has the tabs Device (Wi-Fi row, Start/Stop,
  recording, refresh), Info (Bluetooth address, sensor, IP address, hostname from `info.get`,
  open question 37) and Diagnostics (scanner log; protocol traffic in debug builds), and a
  connection dot (green connected, amber connecting, gray otherwise).
- **Built (2026-12-07):** a Scans card on the Device tab lists the scan folders, 10 a page
  with a search, with rename and a delete behind a 5-second countdown (open question 39).
  The list was read from the dev board on the phone; a real rename and delete are not yet
  tested there.
- **Built (2026-12-09):** the Scans card moved to a new Scans tab; its pages are replaced by a
  list at most six rows tall that scrolls by swipe, without a scrollbar. A tap selects a scan,
  the newest by default. The Summary card follows the selection once the scanner has
  `scans.summary` (open question 40; dLidar's change scans-summary awaits approval).

## 7. Release
- Release signing, CI (build and tests on every push), Play Store listing.
- Accessibility and translations if needed.
- **Done (2026-11-04):** own high-contrast Material 3 themes (no dynamic color): dark for dark
  places (true black, white text, bright accents), light with the same contrast; a sun/moon
  button switches them, the choice is kept, and until then the phone's dark mode is followed.
- Test on several phones and Android versions (8 to the latest).

- **Built (2026-12-09):** the phone vibrates once for each new blind passage and each new sensor fault (dLidar's sensor_fault warning), on any screen; a status read or a reconnect does not repeat it.
