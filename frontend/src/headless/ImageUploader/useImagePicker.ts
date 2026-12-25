import { useCallback } from 'react'

import type { ImageLimits, ImageRejection } from './types'

function megabytes(bytes: number) {
  return `${Math.round(bytes / (1024 * 1024))} MB`
}

/** Splits picked files into the ones to upload and the ones refused, with a message for each. */
export function checkImages(files: readonly File[], limits: ImageLimits, currentCount: number) {
  const accepted: File[] = []
  const rejected: ImageRejection[] = []
  for (const file of files) {
    if (!limits.accept.includes(file.type)) rejected.push({ file, reason: 'type', message: `${file.name} isn’t a JPEG or PNG.` })
    else if (file.size > limits.maxBytes) rejected.push({ file, reason: 'size', message: `${file.name} is over ${megabytes(limits.maxBytes)}.` })
    else if (currentCount + accepted.length >= limits.maxCount)
      rejected.push({ file, reason: 'count', message: `${file.name} wasn’t added. A room can have ${limits.maxCount} photos.` })
    else accepted.push(file)
  }
  return { accepted, rejected }
}

export function useImagePicker(limits: ImageLimits, currentCount: number) {
  return useCallback((files: readonly File[]) => checkImages(files, limits, currentCount), [limits, currentCount])
}
