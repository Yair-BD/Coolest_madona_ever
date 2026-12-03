# Android App Development Tracker (`android_app/`)

## 1. Agent Operating Rules & Constraints
- **Scope Boundary:** Modify files ONLY inside `android_app/` (and `README.md` at milestone completion). Never touch `dongle_firmware/` or `ptt_remote_firmware/`.
- **Terminology:** Airsoft / MilSim wireless audio and PTT bridge. Strictly NO military terminology in code, comments, UI strings, or docs.
- **Git Workflow:**
  - Branch: `feat/phase5-android-app`
  - Make small, atomic commits prefixed with `[APP]` (e.g., `[APP] Add SPP Bluetooth manager`).
  - Mark tasks `[x]` immediately upon verification.
- **Tech Stack & Offline Policy:**
  - Language: Kotlin | `minSdk = 26` | `targetSdk = 34`
  - 100% Offline: Do NOT add `android.permission.INTERNET` or any cloud/network libraries.
- **Bluetooth Classic Only (NO BLE):**
  - Transport: Classic Bluetooth RFCOMM / SPP.
  - Standard SPP UUID: `00001101-0000-1000-8000-00805F9B34FB`
  - Target Dongle Name: `Coolest_Madona_Dongle`

## 2. Fixed ASCII Line Protocol Reference
- **Outgoing (`App -> Dongle`):**
  - `STATUS?\n` — Query PTT state, FW stage, and connected headset MAC.
  - `PTT:1\n` / `PTT:0\n` — Momentary test PTT (MUST send `PTT:0\n` on both `ACTION_UP` and `ACTION_CANCEL`).
  - `SCAN:START\n` — Start Classic BT inquiry scan on dongle.
  - `PAIR:<XX:XX:XX:XX:XX:XX>\n` — Connect dongle to target headset MAC.
  - `BOND:SAVE\n` / `BOND:CLEAR\n` — Save or clear persistent bond in dongle NVS.
- **Incoming (`Dongle -> App`):**
  - `HELLO:COOLEST_MADONA_DONGLE`
  - `STATUS:PTT=<0|1>,FW=<STAGE>`
  - `ACK:<CMD>`
  - `EVENT:PTT=<0|1>`
  - `ERR:<REASON>`

---

## 3. Implementation Milestones

### Milestone 5.1: Project Scaffold & Manifest Permissions
- [x] Initialize Android Kotlin project inside `android_app/` (`com.coolestmadona.app`, `minSdk = 26`, `targetSdk = 34`).
- [x] Configure `AndroidManifest.xml` with offline-only permissions:
  - [x] API 31+: `BLUETOOTH_SCAN` (`usesPermissionFlags="neverForLocation"`), `BLUETOOTH_CONNECT`.
  - [x] API <= 30: `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION` (`maxSdkVersion="30"`).
- [x] Verify clean Gradle debug build (`./gradlew assembleDebug`).
- [x] Commit: `[APP] Initialize Kotlin project scaffold and BT Classic permissions`.

### Milestone 5.2: Runtime Permission Gatekeeper
- [x] Create `PermissionHelper.kt` to check and request runtime permissions cleanly by Android API level.
- [x] Build permission onboarding/fallback UI state when Bluetooth is disabled or permissions are denied.
- [x] Verify on emulator / Android device across API levels.
- [x] Commit: `[APP] Implement runtime Bluetooth permission handler`.

### Milestone 5.3: Bluetooth Classic SPP Engine & Line Parser
- [x] Create `ProtocolModels.kt` representing outgoing commands and parsed incoming messages (`Hello`, `Status`, `Ack`, `Event`, `Error`, `ScanResult`).
- [x] Create `LineProtocolParser.kt` to parse `\n`-terminated ASCII lines safely and ignore malformed fragments.
- [x] Write unit tests (`LineProtocolParserTest.kt`) covering split packets, `\r\n` vs `\n`, and error frames.
- [x] Create `SppBluetoothManager.kt`:
  - [x] Discover/list bonded Classic BT devices matching `Coolest_Madona_Dongle`.
  - [x] Connect RFCOMM socket using UUID `00001101-0000-1000-8000-00805F9B34FB` on `Dispatchers.IO`.
  - [x] Run background reader coroutine buffering bytes until `0x0A` (`\n`) and emitting parsed events via `StateFlow` / `SharedFlow`.
  - [x] Implement thread-safe `sendCommand(cmd: String)` flushing UTF-8 bytes + `\n`.
  - [x] Handle graceful disconnect and socket cleanup in `onCleared()` / lifecycle stop.
- [ ] Commit: `[APP] Implement Classic SPP socket manager and ASCII line parser`.

### Milestone 5.4: Screen 1 — Connection & Telemetry Dashboard
- [ ] Create `DashboardViewModel.kt` managing connection state, firmware version, live RX/TX state, and status polling (`STATUS?\n` on connect).
- [ ] Build Connection Header UI: Dongle selector/connect button, connection badge, and FW version display.
- [ ] Build Live RX/TX Telemetry Indicator synced in real time with `EVENT:PTT=1` (TX active) and `EVENT:PTT=0` (RX/Idle).
- [ ] Build Hold-Protected **Test PTT** button:
  - [ ] Send `PTT:1\n` on press (`ACTION_DOWN`).
  - [ ] Send `PTT:0\n` on release (`ACTION_UP`) AND gesture cancel (`ACTION_CANCEL`) to prevent stuck TX.
- [ ] Add collapsible Raw Serial Log console (useful for field diagnostics and simulator testing).
- [ ] Commit: `[APP] Build Connection and Telemetry Dashboard with safe Test PTT`.

### Milestone 5.5: Screen 2 — Headset Manager
- [ ] Create `HeadsetViewModel.kt` managing scanned headsets list, active headset MAC, and bond mode state.
- [ ] Implement `SCAN:START\n` trigger with loading state and incoming headset list rendering (Name + MAC).
- [ ] Implement headset connection flow:
  - [ ] Send `PAIR:<MAC>\n`.
  - [ ] Allow user toggle between **Persistent Bond** (`BOND:SAVE\n`) and **One-Time Session**.
- [ ] Implement **Clear Saved Bonds** button sending `BOND:CLEAR\n` with confirmation dialog.
- [ ] Commit: `[APP] Build Headset Manager screen with scan, pair, and bond controls`.

### Milestone 5.6: Hardware-Free Verification & Milestone Wrap-up
- [ ] Test full command/event loop against a Bluetooth Classic SPP Simulator (PC Python RFCOMM server or secondary Android SPP Terminal app).
- [ ] Verify stuck-TX protection (drag finger off Test PTT button and confirm `PTT:0\n` is sent).
- [ ] Verify clean reconnect behavior after simulated dongle power cycle.
- [ ] Update root `README.md` with Phase 5 Android App status and build instructions.
- [ ] Commit: `[APP] Complete Phase 5 verification and update README`.

## 5. App Architecture & Edge-Case Resilience (Must Implement from Day 1)
- [x] **Application-Scoped SPP Manager:** Keep `SppBluetoothManager` scoped to the `Application` lifecycle (never inside an `Activity` or Composable) so screen rotations and configuration changes never drop the RFCOMM socket.
- [x] **Mid-Action State Hydration:** Immediately transmit `STATUS?\n` upon receiving `HELLO:COOLEST_MADONA_DONGLE` and hydrate UI state (`PTT`, `FW`, active headset MAC) exclusively from the response.
- [x] **Silent Disconnect Detection (ACL + Timeout):**
  - [x] Register a `BroadcastReceiver` for `BluetoothDevice.ACTION_ACL_DISCONNECTED` to detect sudden dongle power-off immediately.
  - [x] Enforce a 3-second response timeout per outgoing command so a dead socket never leaves the UI stuck waiting for `ACK`.
- [x] **Sequential Command Queue:** Serialize mutating commands (`SCAN:START`, `PAIR`, `BOND:SAVE`, `BOND:CLEAR`) and disable conflicting UI controls until `ACK`/`ERR` or timeout (always bypassing the queue for emergency `PTT:0\n`).
- [ ] **Phone-Side Headset Conflict Warning:** Query local Classic BT `HEADSET` / `A2DP` profile state to warn the user if the Android phone itself is currently connected to the target headset and blocking dongle pairing.
- [x] **Runtime Adapter & Permission Resilience:** Listen to `BluetoothAdapter.ACTION_STATE_CHANGED`, re-verify permissions in `onResume()`, and guard all Bluetooth API calls against `SecurityException`.

## 4. Secure Coding & Hardening Checklist (Enforced by Agent)
- [x] **Encrypted RFCOMM Only:** Always use `createRfcommSocketToServiceRecord(SPP_UUID)`; never use insecure sockets.
- [x] **Handshake Verification:** Lock command UI until `HELLO:COOLEST_MADONA_DONGLE` is verified.
- [x] **Bounded Line Buffer:** Enforce a strict 256-byte cap per line in `SppBluetoothManager`; flush and drop malformed streams missing `\n` to prevent OOM crashes.
- [x] **Strict Input Sanitization:** Validate MAC addresses via regex `^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$` before sending `PAIR:<MAC>\n`; strip control chars (`\r`, `\n`) from scanned device names.
- [ ] **Fail-Safe PTT Release:** Trigger `PTT:0\n` on `ACTION_UP`, `ACTION_CANCEL`, and `Lifecycle.Event.ON_STOP`.
- [x] **Manifest Hardening:** Set `android:exported="false"` on internal components, enforce `neverForLocation` on `BLUETOOTH_SCAN`, and verify zero `INTERNET` permissions in merged manifest.
- [x] **Log & Storage Hygiene:** Guard verbose logs with `BuildConfig.DEBUG` and store preferences strictly in `MODE_PRIVATE`.
