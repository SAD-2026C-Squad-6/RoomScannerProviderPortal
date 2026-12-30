/**
 * A random key for one create, sent as `Idempotency-Key`. The Catalogue answers a repeat of the same
 * key with what it already saved, so sending the request again can't add anything twice.
 * Not crypto.randomUUID(): browsers only have that one on HTTPS and localhost.
 */
export const makeRequestKey = () => Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) => byte.toString(16).padStart(2, '0')).join('')
