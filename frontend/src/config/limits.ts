/**
 * Limits the contract states for uploads, checked in the browser before anything is sent
 * (the server still enforces them: 409 IMAGE_LIMIT_REACHED, 413 PAYLOAD_TOO_LARGE, 415).
 */

/** At most 10 images per room (PP-ROOM-S05). */
export const ROOM_IMAGE_MAX = 10

/** 5 MiB per image. */
export const IMAGE_MAX_BYTES = 5 * 1024 * 1024

/** JPEG and PNG only. */
export const IMAGE_TYPES: readonly string[] = ['image/jpeg', 'image/png']
