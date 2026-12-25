import type { ReactNode } from 'react'

export interface UploaderImage {
  id: string
  url: string
  alt: string
  /** uploading: shown dimmed with a spinner; its actions are off. */
  status?: 'ready' | 'uploading'
}

export interface ImageLimits {
  accept: readonly string[]
  maxBytes: number
  maxCount: number
}

export interface ImageRejection {
  file: File
  reason: 'type' | 'size' | 'count'
  message: string
}

export interface ImageUploaderProps {
  /** In display order; the first is the cover. */
  images: readonly UploaderImage[]
  limits: ImageLimits
  /** Files that passed the type, size and count checks, in the order picked. */
  onAdd: (files: File[]) => void
  onRemove: (image: UploaderImage) => void
  /** Move to a new position (0 = cover). */
  onMove: (image: UploaderImage, toIndex: number) => void
  /** False shows the photos without the add tile or tile buttons (archived rooms). */
  editable?: boolean
  /** Turns every action off while a change is saving. */
  busy?: boolean
  /** Result of the last change, e.g. "2 photos added. 5 of 10 used." Announced politely. */
  note?: ReactNode
  /** Server refusals, one line each, e.g. "lobby.jpg is over 5 MB." */
  errors?: readonly ReactNode[]
  /** What the photos are of, for button names: "Remove photo 2 of Lake View Double". */
  subject?: string
  className?: string
}
