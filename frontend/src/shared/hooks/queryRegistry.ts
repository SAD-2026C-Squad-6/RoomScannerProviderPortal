/**
 * Lets a change on one screen refresh data shown elsewhere (approving a booking updates the
 * Bookings badge in the header). Queries subscribe with their key; invalidate() refetches every
 * query whose key starts with the given parts.
 */
export type QueryKey = readonly unknown[]

type Listener = { key: QueryKey; refetch: () => void }

const listeners = new Set<Listener>()

export function subscribeQuery(key: QueryKey, refetch: () => void): () => void {
  const listener = { key, refetch }
  listeners.add(listener)
  return () => listeners.delete(listener)
}

function startsWith(key: QueryKey, prefix: QueryKey) {
  return prefix.every((part, index) => Object.is(part, key[index]) || JSON.stringify(part) === JSON.stringify(key[index]))
}

export function invalidateQueries(...prefixes: QueryKey[]): void {
  for (const listener of [...listeners]) {
    if (prefixes.some((prefix) => startsWith(listener.key, prefix))) listener.refetch()
  }
}
