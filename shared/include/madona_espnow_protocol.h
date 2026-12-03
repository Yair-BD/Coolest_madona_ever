#ifndef MADONA_ESPNOW_PROTOCOL_H
#define MADONA_ESPNOW_PROTOCOL_H

/*
 * Pure Standard-C inter-device protocol header shared by:
 *   - dongle_firmware/     (ESP32   / Xtensa)
 *   - ptt_remote_firmware/ (ESP32-C3 / RISC-V)
 *
 * STRICT ISOLATION RULE:
 *   This file MUST NEVER include ESP-IDF, FreeRTOS, or chip-specific headers.
 *   Only standard C integer/size types are permitted here.
 */

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* --- ESP-NOW Wireless PTT Binary Protocol --- */
#define MADONA_ESPNOW_MAGIC            (0x4D44U) /* 'M', 'D' */
#define MADONA_ESPNOW_CHANNEL          (1U)

#define MADONA_CMD_PTT_OFF             (0x00U)
#define MADONA_CMD_PTT_ON              (0x01U)
#define MADONA_CMD_PTT_HOLD            (0x02U)

#define MADONA_PTT_BURST_COUNT         (3U)
#define MADONA_PTT_BURST_SPACING_MS    (5U)
#define MADONA_PTT_HOLD_INTERVAL_MS    (500U)
#define MADONA_PTT_HOLD_TIMEOUT_MS     (1500U)
#define MADONA_PTT_WATCHDOG_MS         (45000U)

typedef struct __attribute__((packed)) {
    uint16_t magic;       /* MADONA_ESPNOW_MAGIC (0x4D44) */
    uint32_t seq;         /* Monotonic counter for 3x burst deduplication */
    uint8_t  cmd;         /* MADONA_CMD_PTT_OFF / ON / HOLD */
    uint16_t battery_mv;  /* Remote battery voltage in millivolts (0 if unknown) */
} madona_ptt_packet_t;

#if defined(__cplusplus)
static_assert(sizeof(madona_ptt_packet_t) == 9, "madona_ptt_packet_t must be exactly 9 packed bytes");
#elif defined(__STDC_VERSION__) && (__STDC_VERSION__ >= 201112L)
_Static_assert(sizeof(madona_ptt_packet_t) == 9, "madona_ptt_packet_t must be exactly 9 packed bytes");
#endif

/* --- Bluetooth Classic SPP ASCII Protocol Constants (Dongle <-> Android App) --- */
#define MADONA_SPP_DEVICE_NAME         "Coolest_Madona_Dongle"
#define MADONA_SPP_HELLO_LINE          "HELLO:COOLEST_MADONA_DONGLE\n"
#define MADONA_SPP_MAX_LINE_BYTES      (256U)
#define MADONA_SPP_ACK_TIMEOUT_MS      (3000U)
#define MADONA_SPP_HANDSHAKE_TIMEOUT_MS (5000U)

#ifdef __cplusplus
}
#endif

#endif /* MADONA_ESPNOW_PROTOCOL_H */
