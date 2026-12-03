# Dongle Firmware Development Tracker (`dongle_firmware/`)

## 1. Agent Operating Rules & Constraints
- **Scope Boundary:** Modify files ONLY inside `dongle_firmware/` (and `README.md` at milestone completion). Never touch `ptt_remote_firmware/` or `android_app/`.
- **Terminology:** Airsoft / MilSim wireless audio and PTT bridge. Strictly NO military terminology in code, comments, logs, or docs.
- **Framework & Target Lock:**
  - **ESP-IDF v5.3.6 (C/C++) ONLY** — NEVER introduce Arduino APIs (`Arduino.h`, `digitalWrite`, etc.).
  - Target MCU: `IDF_TARGET=esp32` (Ai-Thinker **ESP32-Audio-Kit V2.2** with **ES8388** codec).
  - Verify EVERY edit with: `IDF_TARGET=esp32 idf.py -C dongle_firmware build`.
- **Single Source of Truth Protocols:**
  - Strictly implement **Contract A (Bluetooth Classic SPP)** and **Contract B (ESP-NOW RX)** defined in [../PROTOCOL.md](../PROTOCOL.md).
  - Include [../shared/include/madona_espnow_protocol.h](../shared/include/madona_espnow_protocol.h) for the packed 9-byte `madona_ptt_packet_t` struct and timing constants.
- **Git Workflow:**
  - Create feature branches per phase (e.g., `feat/phase1-dongle-hw`, `feat/phase2-dongle-spp`, `feat/phase3-dongle-audio`, `feat/phase4-dongle-espnow`).
  - Make small, atomic commits prefixed with `[DONGLE]` and mark tasks `[x]` immediately upon verification.

## 2. Immutable Pinout Reference (ESP32-Audio-Kit V2.2)
- **Status RGB LED (`WS2812B`):** `GPIO 22` (RMT `led_strip`)
- **PTT Relay (`SRD-03VDC-SL-C`):** `GPIO 19` (**Active-Low**: `0` = TX/Closed, `1` = RX/Open; MUST drive `1` before setting output direction!)
- **On-Board Test PTT (`KEY1`):** `GPIO 36` (Input-only, external pull-up, **Active-Low**)
- **ES8388 I2C:** `SDA = GPIO 33`, `SCL = GPIO 32`
- **ES8388 I2S:** `MCLK = GPIO 0`, `BCLK = GPIO 27`, `LRCK = GPIO 25`, `DOUT = GPIO 26` (to Radio Mic), `DIN = GPIO 35` (from Radio Ear)

---

## 3. Implementation Milestones

### Phase 1: Dongle Core Hardware & Safety (`v0.4.0-dev`)
- [ ] **1.1** Create `components/hw_control/` with `WS2812B` RGB status LED driver on `GPIO 22` (distinct states: Booting, Idle/Standby, Connected, TX Active, Watchdog Fault).
- [ ] **1.2** Implement isolated PTT relay driver on `GPIO 19` (boot safe state `1` before `GPIO_MODE_OUTPUT`) + debounced `KEY1` (`GPIO 36`) local momentary test trigger.
- [ ] **1.3** Implement unified `hw_set_ptt(bool active, ptt_source_t source)` API with 45,000 ms FreeRTOS safety watchdog timer and state-change callback hook (for broadcasting `EVENT:PTT=0/1` to SPP).
- [ ] **1.4** Verify clean `idf.py -C dongle_firmware build` and hardware bench test (relay click on `KEY1` press/release + forced cutoff at 45s).
- [ ] Commit: `[DONGLE] Implement hw_control LED, PTT relay, KEY1, and 45s safety watchdog`.

### Phase 2: NVS & Bluetooth Classic SPP Link (`v0.5.0-dev`)
- [ ] **2.1** Initialize `nvs_flash` persistent storage (with clean erase-and-retry recovery on `ESP_ERR_NVS_NO_FREE_PAGES` / `ESP_ERR_NVS_NEW_VERSION_FOUND`).
- [ ] **2.2** Configure `sdkconfig` for `ESP_BT_MODE_CLASSIC_BT` ONLY (`CONFIG_BTDM_CTRL_MODE_BR_EDR_ONLY=y`), release BLE memory at boot, and advertise `Coolest_Madona_Dongle`.
- [ ] **2.3** Create `components/bt_spp_control/` implementing encrypted Classic SPP server + 256-byte bounded ASCII line parser matching [../PROTOCOL.md](../PROTOCOL.md):
  - [ ] Immediately send `HELLO:COOLEST_MADONA_DONGLE\n` on SPP client connect.
  - [ ] Handle `STATUS?\n` -> `STATUS:PTT=<0|1>,FW=<STAGE>[,HEADSET=<MAC>]\n`.
  - [ ] Handle `PTT:1\n` / `PTT:0\n` -> `ACK:PTT:<1|0>\n` + `EVENT:PTT=<1|0>\n`.
  - [ ] Emit asynchronous `EVENT:PTT=<0|1>\n` on every `hw_control` state change (including `KEY1` and 45s watchdog).
  - [ ] Trigger `hw_set_ptt(false, PTT_SRC_SPP)` immediately if SPP client disconnects while transmitting.
- [ ] **2.4** **Live App Verification:** Connect directly from the `Coolest Madona` Android App (Pixel 7) to the real ESP32 board and verify `HELLO`, `STATUS?`, `Test PTT` drag-off fail-safe, `KEY1` live telemetry sync, and power-cycle reconnect.
- [ ] Commit: `[DONGLE] Implement Classic BT SPP server and Android ASCII protocol`.

### Phase 3: ES8388 Audio & HFP Headset Manager (`v0.6.0-dev`)
- [ ] **3.1** Configure `ES8388` codec over I2C (`GPIO 33/32`) and full-duplex I2S audio routing (`GPIO 0/27/25/26/35`).
- [ ] **3.2** Implement Classic BT device inquiry on `SCAN:START\n`: reply `ACK:SCAN:START\n`, stream discovered audio headsets as `SCAN:<XX:XX:XX:XX:XX:XX>,<SANITIZED_NAME>\n` (strip `\r`, `\n`, control chars).
- [ ] **3.3** Implement headset pairing and NVS bonding (`PAIR:<MAC>\n`, `BOND:SAVE\n`, `BOND:CLEAR\n`) with strict MAC validation and automatic boot reconnect to saved headset MAC.
- [ ] **3.4** Implement `components/bt_hfp_ag/` two-way `HFP Audio Gateway` (CVSD/mSBC SCO) bridging bidirectional voice between `ES8388` radio interface and paired commercial Bluetooth headset.
- [ ] **3.5** **Live App + Audio Verification:** Scan, pair, save persistent bond, power-cycle dongle, confirm automatic headset reconnect without phone, and verify two-way radio audio.
- [ ] Commit: `[DONGLE] Implement ES8388 codec, Classic BT headset scan/bonding, and HFP AG audio`.

### Phase 4 (Dongle Side): Wireless PTT `ESP-NOW` RX (`v0.8.0-dev`)
- [ ] **4.1** Enable minimal Wi-Fi STA (fixed channel `MADONA_ESPNOW_CHANNEL = 1`) with Classic BT + Wi-Fi software coexistence.
- [ ] **4.2** Create `components/espnow_ptt_rx/` including [../shared/include/madona_espnow_protocol.h](../shared/include/madona_espnow_protocol.h):
  - [ ] Validate `len == sizeof(madona_ptt_packet_t)` (9 bytes) and `magic == 0x4D44`.
  - [ ] Enforce paired remote MAC whitelist persisted in NVS (with safe pairing mode).
  - [ ] Deduplicate 3x burst retries via `seq`.
  - [ ] Enforce **1,500 ms hold-loss failsafe** timer calling `hw_set_ptt(false, PTT_SRC_ESPNOW)` if heartbeats stop arriving.
- [ ] **4.3** Verify end-to-end wireless PTT button (`ESP32-C3`) -> Dongle relay + live `EVENT:PTT=1/0` reflection in Android App.
- [ ] Commit: `[DONGLE] Implement ESP-NOW PTT receiver, MAC whitelist, and 1.5s hold-loss failsafe`.

---

## 4. Safety & Hardening Checklist (Enforced by Agent)
- [ ] **No Direct Relay Writes:** Only `hw_set_ptt()` may touch `GPIO 19`; never call `gpio_set_level(19, ...)` from Bluetooth or ESP-NOW callbacks.
- [ ] **Boot Safe Relay State:** Drive `GPIO 19 = 1` (inactive) BEFORE configuring `GPIO_MODE_OUTPUT`.
- [ ] **45s Watchdog + 1.5s Hold-Loss + SPP Disconnect Failsafe:** All three independent cutoff paths verified.
- [ ] **Bounded 256-Byte SPP Line Buffer:** Drop oversized/malformed lines missing `\n` without heap overflow.
- [ ] **Strict MAC & Name Sanitization:** Validate `PAIR:<MAC>` hex format; strip `\r`/`\n`/control bytes from `SCAN:` headset names before transmitting to Android.
- [ ] **Zero Blocking in BT/ESP-NOW Callbacks:** Offload NVS writes, inquiry handling, and state transitions to FreeRTOS tasks/queues.
