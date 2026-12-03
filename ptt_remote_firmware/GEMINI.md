# SUB-PROJECT SPECIFICATION: ptt_remote_firmware (Wireless PTT Button)

## 1. HARDWARE & TARGET SPECIFICATION
- **MCU:** ESP32-C3 (RISC-V Single-Core) — `IDF_TARGET=esp32c3`
- **Board:** **ESP32-C3 SuperMini** powered by 3V `CR2032` coin cell with physical ON-OFF switch.
- **Input:** Momentary SPST Push Button (to GND).

## 2. IMMUTABLE GPIO PINOUT MAP (ESP32-C3 SuperMini)
- **PTT Trigger Button:** `GPIO 3` (**RTC-capable GPIO** with internal Pull-Up, **Active-Low**: `0` = Pressed, `1` = Released). Used for Deep Sleep GPIO wakeup.
- **On-Board Blue Status LED:** `GPIO 8` (**Active-Low**: `0` = ON). Blink briefly on TX only.

## 3. CR2032 BATTERY & DEEP SLEEP RULES
1. **Deep Sleep Default:** When `GPIO 3 == 1` (released) and `PTT_OFF` has been sent 3x, immediately enter Deep Sleep (`esp_deep_sleep_start()`) with `esp_deep_sleep_enable_gpio_wakeup()` on `GPIO 3` (Low-level trigger).
2. **ESP-NOW Only:** NEVER enable Bluetooth or Wi-Fi AP scanning. Use `WIFI_MODE_STA` solely for raw ESP-NOW transmission, then disable Wi-Fi before sleep.
3. **TX Power Cap:** Cap Wi-Fi TX power to ~`11dBm` (`esp_wifi_set_max_tx_power(44)`) to prevent voltage drop on the CR2032 cell.

## 4. TRANSMISSION PROTOCOL & TRACKER
- **Authoritative Wire Protocol:** Follow `../PROTOCOL.md` (Contract B) and include `../shared/include/madona_espnow_protocol.h` (pure Standard-C, 9 packed bytes, fixed channel `1`).
- Wake on `GPIO 3` LOW -> Send `PTT_ON` (`0x01`) 3x (5ms spacing) -> Send `PTT_HOLD` (`0x02`) every 500ms while held -> On release, send `PTT_OFF` (`0x00`) 3x (5ms spacing) -> Deep Sleep.
- **Development Tracker:** Follow and update `ptt_remote_firmware/PTT_REMOTE_TRACKER.md` milestone by milestone.
