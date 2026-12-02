# MASTER PROJECT SPECIFICATION: Coolest_madona_ever
**Tactical Military Radio (H-189/U) Wireless Bluetooth Classic & PTT Bridge**

## 0. CRITICAL AI AGENT MANDATE (READ FIRST BEFORE ANY ACTION)
You are working in a **Multi-Root Monorepo** containing 3 completely separate software targets:
1. **MANDATORY ROUTING RULE:** Before reading, creating, or modifying ANY code inside a sub-directory, you **MUST** first read that sub-directory's dedicated `GEMINI.md` file:
   - Modifying the main audio/radio dongle -> Read `dongle_firmware/GEMINI.md`
   - Modifying the wireless PTT button -> Read `ptt_remote_firmware/GEMINI.md`
   - Modifying the Android control app -> Read `android_app/GEMINI.md`
2. **STRICT ISOLATION RULE:** NEVER mix headers, pinouts, target chips, or libraries between `dongle_firmware` (Xtensa ESP32) and `ptt_remote_firmware` (RISC-V ESP32-C3).
3. **NO BLIND SEARCHING:** Rely on the exact directory map below. Do not scan `build/` or `.espressif/` folders.
4. **FRAMEWORK LOCK:** Both firmware projects use **ESP-IDF v5.3.6 (C/C++) ONLY**. NEVER introduce Arduino frameworks (`Arduino.h`, `digitalWrite`, etc.).
5. **BUILD VERIFICATION:** After ANY firmware edit, verify compilation using:
   - Dongle: `idf.py -C dongle_firmware build`
   - Remote: `idf.py -C ptt_remote_firmware build`

## 1. EXACT REPOSITORY DIRECTORY MAP
- `GEMINI.md` & `.antigravityrules`: Master architecture & routing rules (Root).
- `dongle_firmware/`: Main dongle on Ai-Thinker ESP32-Audio-Kit V2.2 (`IDF_TARGET=esp32`).
  - `dongle_firmware/GEMINI.md`: Pinout, ES8388 Audio, Classic BT & 45s Safety Watchdog rules.
  - `dongle_firmware/main/main.c`: Entry point (`app_main`) & main loop.
  - `dongle_firmware/components/hw_control/`: WS2812B LED (`GPIO 22`), PTT Relay (`GPIO 19`), 45s Watchdog, `KEY1` (`GPIO 36`).
  - `dongle_firmware/components/bt_spp_control/`: Bluetooth Classic GAP + SPP Server for Android App.
- `ptt_remote_firmware/`: Wireless PTT button on ESP32-C3 SuperMini (`IDF_TARGET=esp32c3`).
  - `ptt_remote_firmware/GEMINI.md`: C3 Pinout (`GPIO 3` button, `GPIO 8` LED), ESP-NOW & Deep Sleep rules.
- `android_app/`: Native Android Kotlin companion app.
  - `android_app/GEMINI.md`: Classic BT SPP UUID, ASCII line protocol & UI specs.

## 2. SHARED INTER-DEVICE PROTOCOLS (DO NOT DEVIATE)
- **Dongle <-> Android App (Bluetooth Classic SPP):**
  - Advertised Name: `Coolest_Madona_Dongle` | Framing: ASCII UTF-8 lines ending with `\n`.
  - Commands (App -> Dongle): `STATUS?`, `PTT:1`, `PTT:0`, `SCAN:START`, `PAIR:<MAC>`, `BOND:SAVE`, `BOND:CLEAR`
  - Responses (Dongle -> App): `HELLO:COOLEST_MADONA_DONGLE`, `STATUS:PTT=<0|1>,FW=<STAGE>`, `ACK:<CMD>`, `EVENT:PTT=<0|1>`, `ERR:<REASON>`
- **PTT Remote <-> Dongle (ESP-NOW):**
  - Fixed C struct: Magic Header (`0x4D44`), Sequence Counter, Command (`0x01`=PTT_ON, `0x02`=PTT_HOLD, `0x00`=PTT_OFF), Battery mV.

## 6. MANDATORY VERSIONING & README MAINTENANCE RULE
- `README.md` at the repository root MUST be written strictly in English and serves as the single source of truth for version tracking.
- Whenever completing a development stage or major feature, you MUST update `README.md` by incrementing `Current Version` and updating the milestone status (`[DONE]` / `[NEXT]`).
