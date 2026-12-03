# Inter-Device Protocol Specification (`Coolest_madona_ever`)

This document is the **Single Source of Truth** for all wire protocols across the 3 targets in this monorepo:
- `android_app/` — Offline Android Kotlin Companion App
- `dongle_firmware/` — Main Audio & Radio Hub (`ESP32` / ESP-IDF v5.3.6)
- `ptt_remote_firmware/` — Wireless Wearable PTT Button (`ESP32-C3` / ESP-IDF v5.3.6)

All 3 sub-projects MUST conform strictly to the framing, timeouts, validation rules, and failsafes below.

---

## 1. Contract A: Android App <-> Dongle (`Bluetooth Classic SPP`)

### 1.1 Transport & Framing
| Parameter | Specification |
| :--- | :--- |
| **Bluetooth Mode** | Bluetooth Classic BR/EDR ONLY (NO BLE) |
| **Profile / UUID** | RFCOMM / SPP Standard UUID: `00001101-0000-1000-8000-00805F9B34FB` |
| **Security** | Encrypted RFCOMM ONLY (`createRfcommSocketToServiceRecord` on Android; SPP security enabled on ESP32) |
| **Advertised Name** | `Coolest_Madona_Dongle` |
| **Encoding & Framing** | UTF-8 ASCII text lines terminated with `\n` (`0x0A`). Receivers MUST tolerate optional `\r\n` and ignore blank/malformed lines. |
| **Max Line Length** | **256 bytes** hard cap per line. Any stream exceeding 256 bytes without `\n` MUST be dropped and resynchronized on the next `\n`. |

### 1.2 Handshake & State Hydration Sequence
1. Immediately after an RFCOMM client connects (within **5,000 ms**), the Dongle MUST transmit:
   ```text
   HELLO:COOLEST_MADONA_DONGLE\n
   ```
2. The Android App keeps all command controls locked until `HELLO:COOLEST_MADONA_DONGLE` is verified.
3. Immediately upon receiving `HELLO:COOLEST_MADONA_DONGLE`, the Android App transmits:
   ```text
   STATUS?\n
   ```
4. The Dongle responds with its full current state so the UI hydrates cleanly even mid-session:
   ```text
   STATUS:PTT=<0|1>,FW=<STAGE>[,HEADSET=<XX:XX:XX:XX:XX:XX>]\n
   ```
   - `HEADSET=<MAC>` is omitted when no headset is currently connected/bonded.

### 1.3 Outgoing Commands (`App -> Dongle`)
| Command | Mutating? | Timeout | Dongle Behavior & Expected Response |
| :--- | :---: | :---: | :--- |
| `STATUS?\n` | No | — | Reply `STATUS:PTT=<0|1>,FW=<STAGE>[,HEADSET=<MAC>]\n`. |
| `PTT:1\n` | No | — | Request TX via `hw_set_ptt(true, PTT_SRC_SPP)`. Reply `ACK:PTT:1\n` and emit `EVENT:PTT=1\n` (or `ERR:<REASON>\n`). |
| `PTT:0\n` | **Bypass** | — | Emergency fail-safe release (bypasses app command queue). Immediately call `hw_set_ptt(false, PTT_SRC_SPP)`, reply `ACK:PTT:0\n` and emit `EVENT:PTT=0\n`. |
| `SCAN:START\n` | Yes | 3,000 ms | Reply `ACK:SCAN:START\n` (or `ERR:BUSY\n`), start Classic BT Inquiry (~10s), and stream discovered devices as `SCAN:<XX:XX:XX:XX:XX:XX>,<NAME>\n`. |
| `PAIR:<XX:XX:XX:XX:XX:XX>\n` | Yes | 3,000 ms | Validate uppercase/hex MAC regex `^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$`. Initiate Classic HFP AG link to headset; reply `ACK:PAIR:<MAC>\n` or `ERR:<REASON>\n`. |
| `BOND:SAVE\n` | Yes | 3,000 ms | Persist active headset MAC into Dongle NVS (`nvs_flash`). Reply `ACK:BOND:SAVE\n` or `ERR:NO_ACTIVE_HEADSET\n`. |
| `BOND:CLEAR\n` | Yes | 3,000 ms | Erase saved headset MAC from Dongle NVS. Reply `ACK:BOND:CLEAR\n`. |

### 1.4 Incoming Frames (`Dongle -> App`)
| Frame | Meaning & Validation Rules |
| :--- | :--- |
| `HELLO:COOLEST_MADONA_DONGLE\n` | Mandatory handshake greeting sent on SPP connect. |
| `STATUS:PTT=<0\|1>,FW=<STAGE>[,HEADSET=<MAC>]\n` | Authoritative state snapshot. `PTT` MUST be `0` or `1`; `FW` non-empty; optional `HEADSET` valid 6-byte colon-separated MAC. |
| `ACK:<CMD>\n` | Confirms receipt/acceptance of command (e.g. `ACK:SCAN:START`, `ACK:PAIR:AA:BB:CC:11:22:33`). |
| `EVENT:PTT=<0\|1>\n` | Asynchronous real-time telemetry emitted on **EVERY** PTT state change (whether from App, ESP-NOW Remote, on-board `KEY1`, 45s Watchdog, or disconnect failsafe). |
| `SCAN:<XX:XX:XX:XX:XX:XX>,<NAME>\n` | Discovered nearby Classic BT headset. Dongle MUST strip `\r`, `\n`, and control chars (`< 0x20`) from `<NAME>`. |
| `ERR:<REASON>\n` | Command rejection or safety fault. Standard reasons: `UNKNOWN_CMD`, `INVALID_MAC`, `BUSY`, `NO_ACTIVE_HEADSET`, `WATCHDOG_TIMEOUT`, `NVS_ERROR`, `BT_ERROR`. |

### 1.5 SPP Disconnect Failsafe
- If the SPP link drops while `PTT_SRC_SPP` is holding transmit, the Dongle MUST immediately call `hw_set_ptt(false, PTT_SRC_SPP)`.
- The Android App registers `ACTION_ACL_DISCONNECTED` and `ACTION_STATE_CHANGED` to detect sudden dongle power-off immediately.

---

## 2. Contract B: PTT Remote (`ESP32-C3`) -> Dongle (`ESP32`) (`ESP-NOW`)

### 2.1 Binary Packet Definition
The exact C struct is enforced at compile time via the pure standard-C header [shared/include/madona_espnow_protocol.h](shared/include/madona_espnow_protocol.h) (zero chip-specific includes):

```c
typedef struct __attribute__((packed)) {
    uint16_t magic;       // Always 0x4D44 ('M', 'D'), little-endian
    uint32_t seq;         // Monotonic sequence counter (RTC_DATA_ATTR across deep sleep)
    uint8_t  cmd;         // 0x00 = PTT_OFF, 0x01 = PTT_ON, 0x02 = PTT_HOLD
    uint16_t battery_mv;  // Measured battery voltage in mV (0 if unavailable)
} madona_ptt_packet_t;    // Fixed size: 9 bytes
```

### 2.2 Transmission Rules (`ptt_remote_firmware`)
- **Fixed Wi-Fi Channel:** Channel `1` (`MADONA_ESPNOW_CHANNEL = 1`) for instant zero-scan transmission.
- **TX Power Cap:** Max `~11 dBm` (`esp_wifi_set_max_tx_power(44)`) to prevent CR2032 voltage brownout.
- **Press (`GPIO 3` LOW):** Increment `seq`, transmit `PTT_ON` (`0x01`) **3 times** spaced **5 ms** apart (same `seq` across the 3 burst retries).
- **Hold (`GPIO 3` remains LOW):** Every **500 ms**, increment `seq` and transmit `PTT_HOLD` (`0x02`).
- **Release (`GPIO 3` HIGH):** Increment `seq`, transmit `PTT_OFF` (`0x00`) **3 times** spaced **5 ms** apart, shut down Wi-Fi, and immediately enter Deep Sleep (`esp_deep_sleep_start()`).

### 2.3 Receiver & Failsafe Rules (`dongle_firmware`)
1. **Packet Validation:** Drop any ESP-NOW frame where `len != 9` or `magic != 0x4D44`.
2. **MAC Whitelist:** Accept packets ONLY from the paired `ptt_remote_firmware` MAC stored in NVS (unless Dongle is explicitly in remote-learning mode).
3. **Burst Deduplication:** Ignore duplicate `seq` numbers within the same session (normal artifact of 3x burst retries), while allowing a rebooted remote (`seq` reset) after idle timeout.
4. **1,500 ms Hold-Loss Failsafe:** While `PTT_SRC_ESPNOW` is active, if no `PTT_ON`/`PTT_HOLD` packet arrives within **1,500 ms** (3 missed heartbeats), the Dongle MUST immediately call `hw_set_ptt(false, PTT_SRC_ESPNOW)` and emit `EVENT:PTT=0\n` to Android if connected.
5. **45,000 ms Hardware Watchdog:** Regardless of PTT source (`SPP`, `ESP-NOW`, or `KEY1`), `hw_control` enforces a hard **45-second** cutoff timer and emits `EVENT:PTT=0\n` + `ERR:WATCHDOG_TIMEOUT\n` if triggered.
