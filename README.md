# 🎧 Coolest_madona_ever — Wireless Bluetooth & PTT Bridge for Airsoft / MilSim Radios

![Version](https://img.shields.io/badge/Version-v0.2.0--dev-blue?style=flat-square)
![Framework](https://img.shields.io/badge/ESP--IDF-v5.3.6-orange?style=flat-square)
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

## 🚀 Version Roadmap & Changelog

| Version | Milestone | Highlights | Status |
| :--- | :--- | :--- | :--- |
| **`v0.1.0`** | **Stage 0–1: Core & Hardware** | Monorepo setup, AI guardrails (`GEMINI.md`), `WS2812B` RGB status indicator, isolated PTT relay driver, and 45s safety watchdog. | ✅ `DONE` |
| **`v0.2.0`** | **Stage 2: App Connectivity** | `NVS` persistent storage and Bluetooth Classic `SPP` server (`Coolest_Madona_Dongle`) with real-time ASCII command protocol. | ✅ `DONE` |
| **`v0.3.0`** | **Stage 3: Audio & HFP Link** | `ES8388` codec setup (I2C/I2S), Bluetooth device inquiry, persistent MAC bonding in NVS, and two-way `HFP` voice routing. | 🔄 `NEXT` |
| **`v0.4.0`** | **Stage 4: Wireless PTT** | `ESP32-C3` low-power firmware with `ESP-NOW` transmission, CR2032 brownout tuning, and whitelisted MAC reception. | ⏳ `TODO` |
| **`v1.0.0`** | **Stage 5: Android App & Field Test** | Full Kotlin companion UI and complete RF/range validation for weekend MilSim games. | ⏳ `TODO` |

---

## 🛠️ Quick Build Commands (ESP-IDF v5.3.6)

* **Build Main Backpack Hub (`esp32`):**
- **Main Hub (`esp32`):**
  `unset IDF_TARGET && IDF_TARGET=esp32 idf.py -C dongle_firmware build`
- **PTT Remote (`esp32c3`):**
  `unset IDF_TARGET && IDF_TARGET=esp32c3 idf.py -C ptt_remote_firmware build`