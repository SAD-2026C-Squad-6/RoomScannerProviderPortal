/** Someone else saved the room since it was read: reload before saving again. */
export class RoomConflict extends Error {
  constructor(options: { cause?: unknown } = {}) {
    super('The room changed since it was read.', options)
    this.name = 'RoomConflict'
  }
}

export type PhotoRejectionReason = 'type' | 'size' | 'count' | 'not-on-sale' | 'other'

/** A photo the Catalogue refused, with the file it was. */
export class PhotoRejection extends Error {
  readonly reason: PhotoRejectionReason
  readonly fileName: string

  constructor(fileName: string, reason: PhotoRejectionReason, options: { cause?: unknown } = {}) {
    super(`${fileName} was refused: ${reason}`, options)
    this.name = 'PhotoRejection'
    this.fileName = fileName
    this.reason = reason
  }
}
