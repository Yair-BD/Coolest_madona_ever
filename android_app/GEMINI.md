# SUB-PROJECT SPECIFICATION: android_app (Tactical Control Companion App)

## 1. PLATFORM & ARCHITECTURE
- **Language:** Kotlin (Android SDK 26+ min, SDK 34+ target).
- **Connectivity:** **Bluetooth Classic RFCOMM / SPP ONLY** (UUID: `00001101-0000-1000-8000-00805F9B34FB`).
- **Offline Operation:** 100% offline; zero internet or cloud dependencies.

## 2. PERMISSIONS & THREADING
- **Permissions:** `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` (`neverForLocation`) on Android 12+; `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION` on Android 11 and below.
- **Threading:** Dedicated background Coroutine / I/O Reader Thread buffering incoming bytes until `\n` (`0x0A`).

## 3. LINE PROTOCOL WITH DONGLE (`Coolest_Madona_Dongle`)
- **Outgoing Commands (App -> Dongle):**
  - `STATUS?\n` -> Request PTT state, firmware stage, and connected headset MAC.
  - `PTT:1\n` / `PTT:0\n` -> Momentary test PTT trigger (MUST send `PTT:0\n` on `ACTION_UP` or `ACTION_CANCEL`).
  - `SCAN:START\n` -> Trigger Classic BT Inquiry on dongle for nearby headsets.
  - `PAIR:<XX:XX:XX:XX:XX:XX>\n` -> Connect dongle to selected headset.
  - `BOND:SAVE\n` / `BOND:CLEAR\n` -> Save or erase persistent headset MAC in Dongle NVS.

## 4. CORE UI SCREENS & PROTOCOL CONTRACT
1. **Connection & Telemetry Dashboard:** Dongle connection status, live Radio RX/TX indicator (`EVENT:PTT=1/0`), guarded Test PTT button, and collapsible Raw Serial Log.
2. **Headset Manager:** Nearby headset list (`SCAN:<MAC>,<NAME>`), Persistent Bond vs. One-Time session toggle, Clear Pairing button, and Multipoint-friendly phone audio conflict notice.
- **Authoritative Wire Protocol:** Strictly follow `../PROTOCOL.md` (Contract A) and track progress in `android_app/ANDROID_TRACKER.md`.
