/** Query keys for catalogue data; changes invalidate by prefix. */
export const roomsKeys = {
  all: ['catalogue'] as const,
  reference: ['catalogue', 'reference'] as const,
  branches: ['catalogue', 'branches'] as const,
  rooms: ['catalogue', 'rooms'] as const,
  archived: ['catalogue', 'archived-rooms'] as const,
  room: (roomId: string) => ['catalogue', 'rooms', roomId] as const,
}
