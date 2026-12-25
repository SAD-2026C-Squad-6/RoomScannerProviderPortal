import { useCallback, useRef, useState, type ChangeEvent, type DragEvent } from 'react'

import type { RejectedFile, UploaderImage } from './types'

export function formatMegabytes(bytes: number): string {
  const mb = bytes / (1024 * 1024)
  return `${Number.isInteger(mb) ? mb : mb.toFixed(1)} MB`
}

/** "JPEG or PNG" from ['image/jpeg', 'image/png']. */
export function describeTypes(types: readonly string[]): string {
  const names = types.map((type) => (type.split('/')[1] ?? type).toUpperCase())
  return names.length <= 1 ? (names[0] ?? '') : `${names.slice(0, -1).join(', ')} or ${names.at(-1)}`
}

export interface FileRules {
  /** How many more files fit. */
  remaining: number
  /** The gallery's size, for the message when it is full. */
  maxImages: number
  maxBytes: number
  acceptedTypes: readonly string[]
}

/** Checks type, size and count before anything is sent (Nielsen #5: error prevention). */
export function validateFiles(files: readonly File[], rules: FileRules): { accepted: File[]; rejected: RejectedFile[] } {
  const accepted: File[] = []
  const rejected: RejectedFile[] = []
  for (const file of files) {
    const name = file.name
    if (!rules.acceptedTypes.includes(file.type)) {
      rejected.push({ name, reason: `${name} isn’t a ${describeTypes(rules.acceptedTypes)}.` })
    } else if (file.size > rules.maxBytes) {
      rejected.push({ name, reason: `${name} is over ${formatMegabytes(rules.maxBytes)}.` })
    } else if (file.size === 0) {
      rejected.push({ name, reason: `${name} is empty.` })
    } else if (accepted.length >= rules.remaining) {
      rejected.push({ name, reason: `${name} wasn’t added. A room can have ${rules.maxImages} photos.` })
    } else {
      accepted.push(file)
    }
  }
  return { accepted, rejected }
}

/** Moves `id` by `delta` places and returns the new order, or null if it can't move. */
export function moveImage(ids: readonly string[], id: string, delta: number): string[] | null {
  const from = ids.indexOf(id)
  const to = from + delta
  if (from < 0 || to < 0 || to >= ids.length || delta === 0) return null
  const next = [...ids]
  next.splice(from, 1)
  next.splice(to, 0, id)
  return next
}

export interface UseImageUploaderOptions {
  images: readonly UploaderImage[]
  maxImages: number
  maxBytes: number
  acceptedTypes: readonly string[]
  onUpload: (files: File[]) => void
  onReorder?: (ids: string[]) => void
  disabled?: boolean
  pending?: readonly string[]
}

/** Behaviour of a gallery uploader: file picking, drag and drop, validation and reordering. */
export function useImageUploader({
  images,
  maxImages,
  maxBytes,
  acceptedTypes,
  onUpload,
  onReorder,
  disabled = false,
  pending = [],
}: UseImageUploaderOptions) {
  const inputRef = useRef<HTMLInputElement>(null)
  const [rejected, setRejected] = useState<RejectedFile[]>([])
  const [dragActive, setDragActive] = useState(false)

  const used = images.length + pending.length
  const remaining = Math.max(0, maxImages - used)
  const isUploading = pending.length > 0
  const canAdd = !disabled && !isUploading && remaining > 0

  const addFiles = useCallback(
    (files: readonly File[]) => {
      if (disabled || isUploading || files.length === 0) return
      const result = validateFiles(files, { remaining, maxImages, maxBytes, acceptedTypes })
      setRejected(result.rejected)
      if (result.accepted.length > 0) onUpload(result.accepted)
    },
    [acceptedTypes, disabled, isUploading, maxBytes, maxImages, onUpload, remaining],
  )

  const openPicker = useCallback(() => {
    if (canAdd) inputRef.current?.click()
  }, [canAdd])

  const onInputChange = useCallback(
    (event: ChangeEvent<HTMLInputElement>) => {
      addFiles(Array.from(event.target.files ?? []))
      // Let the same file be picked again after it was rejected or removed.
      event.target.value = ''
    },
    [addFiles],
  )

  const dropzoneProps = {
    onDragEnter: (event: DragEvent) => {
      event.preventDefault()
      if (canAdd) setDragActive(true)
    },
    onDragOver: (event: DragEvent) => {
      event.preventDefault()
    },
    onDragLeave: (event: DragEvent) => {
      event.preventDefault()
      setDragActive(false)
    },
    onDrop: (event: DragEvent) => {
      event.preventDefault()
      setDragActive(false)
      if (canAdd) addFiles(Array.from(event.dataTransfer?.files ?? []))
    },
  }

  const move = (id: string, delta: number) => {
    if (disabled || !onReorder) return
    const next = moveImage(
      images.map((image) => image.id),
      id,
      delta,
    )
    if (next) onReorder(next)
  }

  /** Moves a photo to the front, where it becomes the cover. */
  const makeCover = (id: string) => {
    const index = images.findIndex((image) => image.id === id)
    if (index > 0) move(id, -index)
  }

  return {
    inputRef,
    inputProps: {
      ref: inputRef,
      type: 'file' as const,
      accept: acceptedTypes.join(','),
      multiple: remaining > 1,
      onChange: onInputChange,
      disabled: !canAdd,
      tabIndex: -1,
    },
    dropzoneProps,
    openPicker,
    addFiles,
    move,
    makeCover,
    rejected,
    clearRejected: () => setRejected([]),
    dragActive,
    used,
    remaining,
    canAdd,
    isUploading,
  }
}
