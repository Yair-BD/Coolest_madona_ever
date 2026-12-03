# 🎧 Coolest_madona_ever — Wireless Bluetooth & PTT Bridge for Airsoft / MilSim Radios

![Version](https://img.shields.io/badge/Version-v0.3.0--dev-blue?style=flat-square)
![Framework](https://img.shields.io/badge/ESP--IDF-v5.3.6-orange?style=flat-square)
![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-3DDC84?style=flat-square)
![Hardware](https://img.shields.io/badge/MCU-ESP32%20%2B%20ESP32--C3-green?style=flat-square)
![Use Case](https://img.shields.io/badge/Comms-Airsoft%20%2F%20MilSim%20Radio-lightgrey?style=flat-square)

**Cut the cord on your Airsoft & MilSim comms rig!**  
`Coolest_madona_ever` is a modular, **zero-solder** wireless audio and Push-To-Talk (PTT) bridge designed for outdoor two-way radios (U-229 / 3.5mm TRS audio interfaces). Drop the ruggedized transceiver box into your backpack, pair any standard Bluetooth headset, and trigger your radio wirelessly from a coin-cell button mounted on your vest or finger.

---

## ✨ Key Features
* **Universal Bluetooth Classic Audio:** Connects to standard commercial Bluetooth headsets (`HFP Audio Gateway`) — no proprietary tactical headsets required.
* **Sub-10ms Wireless PTT (`ESP-NOW`):** Ultra-fast, deterministic trigger link from a CR2032-powered remote button with multi-month standby via Deep Sleep.
* **100% Offline Android Configurator:** Manage headset scanning, persistent pairing, and live radio telemetry over Bluetooth Classic (`SPP`) with zero internet or cellular dependency.
* **Built-In Anti-Stuck-Mic Watchdog:** Hardware-enforced 45-second cutoff timer and automatic disconnect failsafe ensure you never accidentally jam the team channel.
* **Field-Ready & Zero-Solder:** Built with screw terminals, WAGO lever connectors, ferrite RF chokes, and an IP65 weatherproof enclosure.

---

## 🏗️ System Architecture

| Module | Hardware Target | Protocol | Role in the Rig |
| :--- | :--- | :--- | :--- |
| **`dongle_firmware/`** | **ESP32-Audio-Kit V2.2** (`ES8388` Codec), 3V Relay (`GPIO 19`), `WS2812B` RGB LED (`GPIO 22`), `10KΩ` Mic Potentiometer, `1000mAh` LiPo in IP65 box | **Bluetooth Classic** (`HFP AG` + `SPP`) & **ESP-NOW RX** | Main backpack hub: physically keys the radio PTT line, bridges bidirectional audio to the headset, and runs the 45s safety watchdog. |
| **`ptt_remote_firmware/`** | **ESP32-C3 SuperMini**, `CR2032` coin cell with physical cutoff switch, momentary vest/finger button (`GPIO 3`) | **ESP-NOW TX** (`<10ms` latency) | Wearable wireless PTT: sleeps at microamp draw and wakes instantly on button press to key the main hub. |
| **`android_app/`** | Android Smartphone (`SDK 26+` / Kotlin) | **Bluetooth Classic SPP** (`Coolest_Madona_Dongle`) | Offline field utility for discovering nearby headsets, saving persistent NVS pairings, and testing PTT status. |

---

## 📱 Companion Android App (`android_app/`)

100% offline Kotlin + Jetpack Compose field configurator communicating directly with the hub over encrypted Bluetooth Classic SPP (see [PROTOCOL.md](PROTOCOL.md)).

<table>
  <tr>
    <td align="center" width="50%">
      <strong>Connection &amp; Telemetry Dashboard</strong><br/><br/>
      <img src="docs/images/app_dashboard.jpg" alt="Coolest Madona Connection and Telemetry Dashboard" width="280" /><br/>
      <sub>Select the paired hub, verify the <code>HELLO</code> handshake, monitor live <code>RX / TX</code> state, hold-test PTT with drag-off &amp; background fail-safe, and inspect raw SPP traffic.</sub>
    </td>
    <td align="center" width="50%">
      <strong>Headset Manager &amp; Bond Controls</strong><br/><br/>
      <img src="docs/images/app_headsets.jpg" alt="Coolest Madona Headset Manager" width="280" /><br/>
      <sub>Trigger dongle-side Classic BT inquiry (<code>SCAN:START</code>), pair nearby headsets, choose <strong>Persistent Bond</strong> (<code>BOND:SAVE</code> to NVS) or <strong>One-Time Session</strong>, and clear saved bonds.</sub>
    </td>
  </tr>
</table>

---

## 🚀 Version Roadmap & Changelog

### Phase 0: Repo & Environment Setup (`v0.0.1`) - [DONE]
- [x] **0.1** Monorepo folder layout (Dongle, Remote, Android)
- [x] **0.2** ESP-IDF v5.3.6 dual-target build (`esp32` + `esp32c3`)
- [x] **0.3** Hierarchical `GEMINI.md` agent rules & `.gitignore`

### Phase 1: Dongle Core Hardware (`v0.1.0`) - [NEXT]
- [ ] **1.1** `WS2812B` RGB status LED driver (`GPIO 22`)
- [ ] **1.2** Isolated PTT relay (`GPIO 19`) + `KEY1` (`GPIO 36`)
- [ ] **1.3** 45-second anti-stuck-mic FreeRTOS safety watchdog

### Phase 2: Dongle <-> Phone Link (`v0.2.0`) - [TODO]
- [ ] **2.1** `NVS` persistent flash storage initialization
- [ ] **2.2** Bluetooth Classic `SPP` server (`Coolest_Madona_Dongle`)
- [ ] **2.3** ASCII line command parser (`STATUS?`, `PTT:1`, `PTT:0`)

### Phase 3: Dongle Audio & Headset (`v0.3.0`) - [TODO]
- [ ] **3.1** `ES8388` codec I2C config & I2S audio routing
- [ ] **3.2** Bluetooth Classic device inquiry (headset scanning)
- [ ] **3.3** Persistent headset MAC bonding in `NVS`
- [ ] **3.4** Two-way `HFP Audio Gateway` voice stream

### Phase 4: Wireless PTT Remote (`v0.4.0`) - [TODO]
- [ ] **4.1** `ESP32-C3` wakeup (`GPIO 3`) & Deep Sleep loop
- [ ] **4.2** `ESP-NOW` TX packets (`PTT_ON`, `PTT_HOLD`, `PTT_OFF`)
- [ ] **4.3** Dongle `ESP-NOW` RX listener & MAC whitelist pairing

### Phase 5: Android App & Field Rig (`v0.3.0-dev` / `android_app/`) - [DONE]
- [x] **5.1** Offline Kotlin `SPP` background socket manager (encrypted RFCOMM, `HELLO` handshake verification, 256-byte bounded parser, ACL disconnect detection, sequential command queue with `PTT:0` emergency bypass)
- [x] **5.2** Connection & Telemetry Dashboard (live RX/TX indicator, hold-protected Test PTT with drag-off & `ON_STOP` fail-safe, collapsible Raw Serial Log) and Headset Manager (`SCAN:START`, `PAIR`, Persistent Bond vs. One-Time Session, `BOND:CLEAR`, Multipoint-friendly phone audio conflict notice)
- [x] **5.3** Hardware-free Bluetooth Classic SPP verification via Windows COM simulator (`android_app/tools/dongle_spp_simulator.ps1`)
---

## 🛠️ Quick Build Commands

### Firmware (ESP-IDF v5.3.6)
- **Main Hub (`esp32`):**
  `unset IDF_TARGET && IDF_TARGET=esp32 idf.py -C dongle_firmware build`
- **PTT Remote (`esp32c3`):**
  `unset IDF_TARGET && IDF_TARGET=esp32c3 idf.py -C ptt_remote_firmware build`

### Android App (Kotlin / Jetpack Compose — 100% Offline)
- **Debug APK & Unit Tests (Windows PowerShell):**
  ```powershell
  Set-Location android_app
  .\gradlew.bat assembleDebug testDebugUnitTest --offline
  ```
- **Hardware-Free SPP Simulator (Windows Incoming Bluetooth COM Port):**
  ```powershell
  powershell -ExecutionPolicy Bypass -File .\android_app\tools\dongle_spp_simulator.ps1 -Port COM14
  ```