import type { ReactNode } from 'react'

import type { StatusTone } from '@/config/reference'

import type { Room } from '../../hooks'

export interface RoomCardState {
  room: Room
  title: string
  /** "Double · Sleeps 2". */
  summary: string
  /** Branch name when the consumer knows it, else null. */
  branchName: string | null
  status: { label: string; tone: StatusTone; hint: string }
  /** Why a draft was refused, if it was. */
  statusReason: string | null
  cover: { src: string; alt: string } | null
  imageCount: number
  amenityLabels: string[]
  editable: boolean
  selected: boolean
}

export type RoomCardLayout = 'row' | 'summary'

export interface RoomCardProps {
  room: Room
  /** `row`: a row in the rooms list. `summary`: the header of the room's own page. */
  layout?: RoomCardLayout
  /** The room's branch, shown with its type ("Sunrise Da Lat, Double"). */
  branchName?: string | null
  selected?: boolean
  /** Where the room's page is; the name becomes a link to it. */
  href?: string
  /** Called on a plain click of the link, for in-app navigation. Modified clicks (new tab) are left to the browser. */
  onSelect?: (roomId: string) => void
  /** Page-specific actions (e.g. Archive), rendered with the room. */
  actions?: ReactNode
  /** Heading level of the room name, to fit the page outline. */
  headingLevel?: 1 | 2 | 3
  /** Fully custom presentation over the same derived state (headless use). */
  children?: (state: RoomCardState) => ReactNode
}
