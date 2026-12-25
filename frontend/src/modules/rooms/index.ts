/** Public API of the rooms module: pages and other modules import only from here. */
export { RoomManager } from './components/RoomManager'
export type { RoomManagerProps } from './components/RoomManager'
export { RoomList } from './components/RoomList'
export { RoomCard, RoomStatusBadge, useRoomCard } from './components/RoomCard'
export type { RoomCardProps, RoomCardState, RoomCardLayout } from './components/RoomCard'
export type { Room, RoomImage, RoomStatus } from './hooks'
