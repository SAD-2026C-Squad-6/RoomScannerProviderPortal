/** Room images (PP-ROOM-S05; Catalogue: JPEG or PNG, 5 MB each, 10 per room). */
export const imageLimits = {
  accept: ['image/jpeg', 'image/png'] as readonly string[],
  maxBytes: 5 * 1024 * 1024,
  maxCount: 10,
} as const
