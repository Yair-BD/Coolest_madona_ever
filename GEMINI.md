# MASTER PROJECT SPECIFICATION: Coolest_madona_ever
**Tactical Military Radio (H-189/U) Wireless Bluetooth Classic & PTT Bridge**

## 0. CRITICAL AI AGENT MANDATE (READ FIRST BEFORE ANY ACTION)
You are working in a **Multi-Root Monorepo** containing 3 completely separate software targets:
1. **MANDATORY ROUTING RULE:** Before reading, creating, or modifying ANY code inside a sub-directory, you **MUST** first read that sub-directory's dedicated `GEMINI.md` file:
   - Modifying the main audio/radio dongle -> Read `dongle_firmware/GEMINI.md`
   - Modifying the wireless PTT button -> Read `ptt_remote_firmware/GEMINI.md`
   - Modifying the Android control app -> Read `android_app/GEMINI.md`
2. **STRICT ISOLATION RULE:** NEVER mix headers, pinouts, target chips, or libraries between `dongle_firmware` (Xtensa ESP32) and `ptt_remote_firmware` (RISC-V ESP32-C3). The ONLY shared code permitted between them is pure Standard-C wire-protocol definitions in `shared/include/` (zero ESP-IDF or chip headers).
3. **NO BLIND SEARCHING:** Rely on the exact directory map below. Do not scan `build/` or `.espressif/` folders.
4. **FRAMEWORK LOCK:** Both firmware projects use **ESP-IDF v5.3.6 (C/C++) ONLY**. NEVER introduce Arduino frameworks (`Arduino.h`, `digitalWrite`, etc.).
5. **BUILD VERIFICATION:** After ANY firmware edit, verify compilation using:
   - Dongle: `idf.py -C dongle_firmware build`
   - Remote: `idf.py -C ptt_remote_firmware build`

## 1. EXACT REPOSITORY DIRECTORY MAP
- `GEMINI.md` & `.antigravityrules`: Master architecture & routing rules (Root).
- `PROTOCOL.md`: **Single Source of Truth** wire protocol specification for all 3 targets (SPP ASCII + ESP-NOW binary).
- `shared/include/madona_espnow_protocol.h`: Pure Standard-C packed 9-byte ESP-NOW struct & shared protocol constants (zero chip headers).
- `dongle_firmware/`: Main dongle on Ai-Thinker ESP32-Audio-Kit V2.2 (`IDF_TARGET=esp32`).
  - `dongle_firmware/GEMINI.md` & `dongle_firmware/DONGLE_TRACKER.md`: Pinout, ES8388 Audio, Classic BT, 45s Watchdog rules & milestone tracker.
  - `dongle_firmware/main/main.c`: Entry point (`app_main`) & main loop.
  - `dongle_firmware/components/hw_control/`: WS2812B LED (`GPIO 22`), PTT Relay (`GPIO 19`), 45s Watchdog, `KEY1` (`GPIO 36`).
  - `dongle_firmware/components/bt_spp_control/`: Bluetooth Classic GAP + SPP Server for Android App.
- `ptt_remote_firmware/`: Wireless PTT button on ESP32-C3 SuperMini (`IDF_TARGET=esp32c3`).
  - `ptt_remote_firmware/GEMINI.md` & `ptt_remote_firmware/PTT_REMOTE_TRACKER.md`: C3 Pinout (`GPIO 3` button, `GPIO 8` LED), ESP-NOW, Deep Sleep rules & milestone tracker.
- `android_app/`: Native Android Kotlin companion app (Phase 5 `[DONE]`).
  - `android_app/GEMINI.md` & `android_app/ANDROID_TRACKER.md`: Classic BT SPP UUID, ASCII line protocol, UI specs & milestone tracker.
  - `android_app/tools/dongle_spp_simulator.ps1`: Windows Incoming Bluetooth COM Port SPP simulator.

## 2. SHARED INTER-DEVICE PROTOCOLS (DO NOT DEVIATE — SEE `PROTOCOL.md`)
- **Authoritative Spec:** Always consult `PROTOCOL.md` before modifying any communication code.
- **Dongle <-> Android App (Bluetooth Classic SPP):**
  - Advertised Name: `Coolest_Madona_Dongle` | Framing: UTF-8 ASCII lines ending with `\n` (256-byte hard cap per line).
  - Commands (App -> Dongle): `STATUS?`, `PTT:1`, `PTT:0` (emergency bypass), `SCAN:START`, `PAIR:<MAC>`, `BOND:SAVE`, `BOND:CLEAR`
  - Responses (Dongle -> App): `HELLO:COOLEST_MADONA_DONGLE`, `STATUS:PTT=<0|1>,FW=<STAGE>[,HEADSET=<MAC>]`, `ACK:<CMD>`, `EVENT:PTT=<0|1>`, `SCAN:<MAC>,<NAME>`, `ERR:<REASON>`
- **PTT Remote <-> Dongle (ESP-NOW):**
  - Shared pure-C struct (`shared/include/madona_espnow_protocol.h`, 9 packed bytes): Magic (`0x4D44`), `uint32_t seq`, Command (`0x01`=PTT_ON, `0x02`=PTT_HOLD, `0x00`=PTT_OFF), `uint16_t battery_mv`. Fixed channel `1`, 1,500 ms hold-loss failsafe, 45,000 ms hardware watchdog.

## 6. MANDATORY VERSIONING & README MAINTENANCE RULE
- `README.md` at the repository root MUST be written strictly in English and serves as the single source of truth for version tracking.
- Whenever completing a development stage or major feature, you MUST update `README.md` by incrementing `Current Version` and updating the milestone status (`[DONE]` / `[NEXT]`).
