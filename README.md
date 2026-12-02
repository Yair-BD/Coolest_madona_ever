# Coolest_madona_ever - Tactical Radio Bluetooth Classic & PTT Bridge

**Current Version:** `v0.2.0-dev` (Stage 2 Complete: Hardware Control & Bluetooth Classic SPP Server)  
**Toolchain:** ESP-IDF v5.3.6 (C/C++) | Kotlin (Android SDK 26+)

## Overview
A solderless wireless bridge for standard **U-229/U (H-189/U)** tactical military handsets. Connects a ruggedized main transceiver dongle inside the operator's pack to any standard Bluetooth Classic headset and a low-power wireless PTT remote button.

## System Architecture
- **`dongle_firmware/` (`esp32`):** Ai-Thinker ESP32-Audio-Kit V2.2 (ES8388 Codec), SRD-03VDC-SL-C 3V PTT relay (`GPIO 19`), CS-WS2812B RGB status LED (`GPIO 22`), 3.7V 1000mAh LiPo inside an IP65 enclosure. Handles Bluetooth Classic (`HFP AG` + `SPP`), `ESP-NOW` RX, and a 45-second hardware PTT safety watchdog.
- **`ptt_remote_firmware/` (`esp32c3`):** ESP32-C3 SuperMini powered by a CR2032 coin cell with a physical cutoff switch. Operates in Deep Sleep and wakes on `GPIO 3` button press to transmit low-latency (<10ms) `ESP-NOW` PTT packets.
- **`android_app/` (`Kotlin`):** Offline companion app using Bluetooth Classic SPP (`Coolest_Madona_Dongle`) for headset scanning, persistent NVS bonding, and live PTT telemetry.

## Version Roadmap & Changelog
- **`v0.1.0` [DONE] Stage 0-1 (Foundation & Hardware):** Monorepo setup, `GEMINI.md` agent rules, `WS2812B` status LED (`GPIO 22`), PTT relay (`GPIO 19`), `KEY1` test button (`GPIO 36`), and 45s FreeRTOS safety watchdog.
- **`v0.2.0` [DONE] Stage 2 (App Connectivity):** `NVS` flash initialization and Bluetooth Classic `SPP` server (`Coolest_Madona_Dongle`) with ASCII line command protocol.
- **`v0.3.0` [NEXT] Stage 3 (Audio & Headset HFP):** `ES8388` codec driver (I2C/I2S), Bluetooth Classic device inquiry, persistent MAC bonding in NVS, and bidirectional `HFP Audio Gateway` audio routing.
- **`v0.4.0` [TODO] Stage 4 (Wireless PTT Remote):** `ESP32-C3` firmware with `ESP-NOW` TX, CR2032 deep-sleep power management, and whitelisted MAC reception on the dongle.
- **`v1.0.0` [TODO] Stage 5 (Android App & Field Hardening):** Native Kotlin control app and full RF/field validation.

## Build Commands
- **Main Dongle (`esp32`):** `unset IDF_TARGET && IDF_TARGET=esp32 idf.py -C dongle_firmware build`
- **PTT Remote (`esp32c3`):** `unset IDF_TARGET && IDF_TARGET=esp32c3 idf.py -C ptt_remote_firmware build`
