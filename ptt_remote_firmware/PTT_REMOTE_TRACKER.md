# Wireless PTT Remote Development Tracker (`ptt_remote_firmware/`)

## 1. Agent Operating Rules & Constraints
- **Scope Boundary:** Modify files ONLY inside `ptt_remote_firmware/` (and `README.md` at milestone completion). Never touch `dongle_firmware/` or `android_app/`.
- **Terminology:** Airsoft / MilSim wireless audio and PTT bridge. Strictly NO military terminology in code, comments, logs, or docs.
- **Framework & Target Lock:**
  - **ESP-IDF v5.3.6 (C/C++) ONLY** — NEVER introduce Arduino APIs (`Arduino.h`, `digitalWrite`, etc.).
  - Target MCU: `IDF_TARGET=esp32c3` (**ESP32-C3 SuperMini** powered by 3V `CR2032` coin cell).
  - Verify EVERY edit with: `IDF_TARGET=esp32c3 idf.py -C ptt_remote_firmware build`.
- **Single Source of Truth Protocol:**
  - Strictly implement **Contract B (ESP-NOW TX)** defined in [../PROTOCOL.md](../PROTOCOL.md).
  - Include [../shared/include/madona_espnow_protocol.h](../shared/include/madona_espnow_protocol.h) for `madona_ptt_packet_t` (9 packed bytes), magic `0x4D44`, command opcodes, channel `1`, and burst/hold timings.
- **Git Workflow:**
  - Branch: `feat/phase4-ptt-remote`
  - Make small, atomic commits prefixed with `[REMOTE]` and mark tasks `[x]` immediately upon verification.

## 2. Immutable Pinout Reference (ESP32-C3 SuperMini)
- **PTT Trigger Button:** `GPIO 3` (RTC-capable GPIO, internal Pull-Up, **Active-Low**: `0` = Pressed, `1` = Released; used for Deep Sleep GPIO wakeup).
- **On-Board Blue Status LED:** `GPIO 8` (**Active-Low**: `0` = ON; brief blink on TX only to preserve CR2032).

---

## 3. Implementation Milestones

### Milestone 4.1: Deep Sleep & Wakeup Core (`ESP32-C3`)
- [ ] Configure `GPIO 3` with internal pull-up and RTC deep-sleep low-level wakeup (`esp_deep_sleep_enable_gpio_wakeup(BIT(3), ESP_GPIO_WAKEUP_GPIO_LOW)`).
- [ ] Configure `GPIO 8` status LED (Active-Low, OFF by default; brief flash on TX burst only).
- [ ] Verify wake-on-press -> stay awake while `GPIO 3 == 0` -> cleanly re-enter `esp_deep_sleep_start()` on release (`GPIO 3 == 1`).
- [ ] Verify clean `IDF_TARGET=esp32c3 idf.py -C ptt_remote_firmware build`.
- [ ] Commit: `[REMOTE] Implement ESP32-C3 GPIO 3 wakeup and deep sleep loop`.

### Milestone 4.2: ESP-NOW TX & CR2032 Power Protection
- [ ] Configure `WIFI_MODE_STA` on fixed channel `MADONA_ESPNOW_CHANNEL` (`1`) with ZERO Bluetooth enabled and ZERO Wi-Fi AP scanning.
- [ ] Enforce CR2032 brownout protection: cap Wi-Fi TX power to ~`11 dBm` via `esp_wifi_set_max_tx_power(44)`.
- [ ] Include [../shared/include/madona_espnow_protocol.h](../shared/include/madona_espnow_protocol.h) and store monotonic `uint32_t seq` in `RTC_DATA_ATTR` so sequence counters survive Deep Sleep.
- [ ] Implement exact [../PROTOCOL.md](../PROTOCOL.md) transmit sequence:
  - [ ] On wake / button press (`GPIO 3 == 0`): increment `seq`, transmit `MADONA_CMD_PTT_ON` (`0x01`) **3x** with **5 ms** spacing.
  - [ ] While button held (`GPIO 3 == 0`): every **500 ms**, increment `seq` and transmit `MADONA_CMD_PTT_HOLD` (`0x02`).
  - [ ] On button release (`GPIO 3 == 1`): increment `seq`, transmit `MADONA_CMD_PTT_OFF` (`0x00`) **3x** with **5 ms** spacing -> cleanly stop ESP-NOW & Wi-Fi -> immediately enter `esp_deep_sleep_start()`.
- [ ] Read supply/battery voltage in mV (where supported, else `0`) into `packet.battery_mv`.
- [ ] Commit: `[REMOTE] Implement ESP-NOW PTT_ON/HOLD/OFF transmitter with CR2032 power cap`.

### Milestone 4.3: End-to-End Hardware & Failsafe Verification
- [ ] Pair remote MAC into Dongle whitelist and verify `<10 ms` wake-to-TX trigger latency.
- [ ] Verify clean hold-and-release (`PTT_ON` -> `PTT_HOLD` -> `PTT_OFF`) reflected live in `Coolest Madona` Android App (`EVENT:PTT=1/0`).
- [ ] Verify stuck-TX failsafes: remove power / walk out of range while holding and confirm Dongle drops TX within `1,500 ms`; hold continuously for 45s and confirm Dongle watchdog cutoff.
- [ ] Update root `README.md` with Phase 4 status and version increment.
- [ ] Commit: `[REMOTE] Verify wireless PTT end-to-end latency and failsafes`.

---

## 4. Battery & Hardening Checklist (Enforced by Agent)
- [ ] **No Bluetooth Stack:** Ensure Bluetooth is completely disabled in `sdkconfig` (`CONFIG_BT_ENABLED` unset) to minimize boot time and RAM/power draw.
- [ ] **TX Power Cap Verified:** `esp_wifi_set_max_tx_power(44)` called BEFORE the first `esp_now_send()`.
- [ ] **Guaranteed Sleep on Release:** Always deinit ESP-NOW/Wi-Fi and enter `esp_deep_sleep_start()` once `GPIO 3 == 1` and `PTT_OFF` 3x burst finishes.
- [ ] **Compile-Time Packet Check:** `_Static_assert(sizeof(madona_ptt_packet_t) == 9)` passes under RISC-V `esp32c3` toolchain.
- [ ] **No Busy-Wait Burn:** Use `vTaskDelay()` / FreeRTOS timers during hold polling rather than spinning CPU cycles.
