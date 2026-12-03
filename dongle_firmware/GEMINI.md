# SUB-PROJECT SPECIFICATION: dongle_firmware (Main Radio & Bluetooth Bridge)

## 1. HARDWARE & TARGET SPECIFICATION
- **MCU:** ESP32 (Xtensa Dual-Core) — `IDF_TARGET=esp32`
- **Board:** Ai-Thinker **ESP32-Audio-Kit V2.2** (with **ES8388** Audio Codec).
- **Radio Interface:** U-229/U 5-pin connector (Pin A=GND, Pin B=Ear/RX, Pin C=PTT, Pin D=Mic/TX) via 3.5mm TRS screw terminals and 10K Ohm potentiometer (`LA42DWQ-22`).

## 2. IMMUTABLE GPIO PINOUT MAP (DO NOT CHANGE OR REASSIGN)
- **Status RGB LED (`CS-WS2812B`):** `GPIO 22` (Driven via RMT `led_strip` component).
- **PTT Relay Trigger (`SRD-03VDC-SL-C` 3V):** `GPIO 19` (**Active-Low**: `0` = Relay Closed/TX, `1` = Open/RX).
- **On-Board Test PTT (`KEY1`):** `GPIO 36` (Input-only with external board pull-up, **Active-Low**).
- **ES8388 I2C Control:** `SDA = GPIO 33`, `SCL = GPIO 32`.
- **ES8388 I2S Audio:** `MCLK = GPIO 0`, `BCLK = GPIO 27`, `LRCK = GPIO 25`, `DOUT = GPIO 26` (to Radio Mic), `DIN = GPIO 35` (from Radio Ear).

## 3. MANDATORY SAFETY & FAILSAFE RULES
1. **45-Second Hardware PTT Watchdog:** NEVER toggle `GPIO 19` directly; ALWAYS call `hw_set_ptt(true/false)` in `components/hw_control`, which enforces a 45,000ms FreeRTOS timer cutoff.
2. **Disconnect Failsafe:** If the active PTT source (Android SPP or ESP-NOW Remote) disconnects or times out while transmitting, firmware MUST immediately call `hw_set_ptt(false)`.
3. **Boot Safe State:** Initialize `GPIO 19` to `1` (Inactive) BEFORE setting output direction.

## 4. BLUETOOTH & WIRELESS STACK RULES
- **Bluetooth Mode:** `ESP_BT_MODE_CLASSIC_BT` ONLY (`CONFIG_BTDM_CTRL_MODE_BR_EDR_ONLY=y`). BLE controller memory is released at boot.
- **Profiles:** `SPP` for Android App (`components/bt_spp_control`) and `HFP AG` (CVSD/mSBC SCO) for two-way headset audio (`components/bt_hfp_ag`).
- **Coexistence:** Minimal Wi-Fi STA MAC-only mode runs with software coexistence solely to receive ESP-NOW packets from the whitelisted `ptt_remote_firmware` MAC.

## 5. PROTOCOL CONTRACT & MILESTONE TRACKER
- **Authoritative Wire Protocol:** Follow `../PROTOCOL.md` (Contract A for Android SPP ASCII lines including `SCAN:<MAC>,<NAME>` & optional `,HEADSET=<MAC>` in `STATUS`, and Contract B for ESP-NOW RX).
- **Shared Binary Header:** Include `../shared/include/madona_espnow_protocol.h` (pure Standard-C, 9 packed bytes, `_Static_assert` verified).
- **Development Tracker:** Follow and update `dongle_firmware/DONGLE_TRACKER.md` milestone by milestone.
