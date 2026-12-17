import type { ReactNode } from 'react'

export interface UploaderImage {
  id: string
  src: string
  alt: string
}

export interface RejectedFile {
  name: string
  /** A whole sentence naming the file, e.g. "pool.webp isn’t a JPEG or PNG." */
  reason: string
}

export interface UploaderTileState {
  index: number
  isCover: boolean
  busy: boolean
  canMoveEarlier: boolean
  canMoveLater: boolean
}

export interface ImageUploaderProps {
  /** Heading for the gallery and the accessible name of its region. */
  label: string
  /** Heading level of the label, to fit the page outline. Default 3. */
  headingLevel?: 2 | 3
  images: readonly UploaderImage[]
  maxImages: number
  maxBytes: number
  /** MIME types, e.g. ['image/jpeg', 'image/png']. */
  acceptedTypes: readonly string[]
  /** Called with the files that passed the type, size and count checks. */
  onUpload: (files: File[]) => void
  onRemove?: (id: string) => void
  /** Called with every image ID in the new order (first = cover). */
  onReorder?: (ids: string[]) => void
  /** Read-only gallery: no adding, removing or reordering. */
  disabled?: boolean
  /** Why the gallery is read-only, shown instead of the drop zone. */
  disabledReason?: ReactNode
  /** Names of files still uploading. While any are, new files are not accepted. */
  pending?: readonly string[]
  /** Images with a change in flight. */
  busyIds?: readonly string[]
  /** Replaces the default tile content (image + "Cover" badge). Controls stay on the tile. */
  renderImage?: (image: UploaderImage, state: UploaderTileState) => ReactNode
}
