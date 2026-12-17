import { ROOM_IMAGE_MAX } from '@/config/limits'

import { ApiErrorCode, isApiError } from '../services'

/** User-facing copy for a failed rooms call, by contract error code (Nielsen #9; design: Errors board). */
export function describeRoomError(error: unknown, fallback = 'Something went wrong on our side. Try again.'): string {
  if (!isApiError(error)) return fallback
  switch (error.code) {
    case ApiErrorCode.VERSION_CONFLICT:
    case ApiErrorCode.CONFLICT:
      return 'Someone saved this room while you were editing. Load the latest version, then make your change again.'
    case ApiErrorCode.IMAGE_LIMIT_REACHED:
      return `A room can have ${ROOM_IMAGE_MAX} photos. Remove one to add another.`
    case ApiErrorCode.PAYLOAD_TOO_LARGE:
      return 'That photo is over 5 MB.'
    case ApiErrorCode.UNSUPPORTED_MEDIA_TYPE:
      return 'That photo isn’t a JPEG or PNG.'
    case ApiErrorCode.NOT_FOUND:
      return 'This room isn’t in your catalogue. The link may be wrong, or the room belongs to another account.'
    case ApiErrorCode.SESSION_EXPIRED:
    case ApiErrorCode.UNAUTHORIZED:
      return 'You’ve been signed out. Sign in again to carry on.'
    case ApiErrorCode.NETWORK_ERROR:
      return 'Can’t reach RoomScanner. Check your connection and try again.'
    case ApiErrorCode.TIMEOUT:
    case ApiErrorCode.SERVICE_UNAVAILABLE:
      return 'The service didn’t answer. Try again in a minute.'
    case ApiErrorCode.RATE_LIMITED:
      return error.message
    default:
      return error.isValidation && error.issues[0] ? error.issues[0].issue : fallback
  }
}

/** One line per refused upload, naming the file (design: Errors › Photo uploads). */
export function describeUploadError(fileName: string, error: unknown): string {
  if (isApiError(error)) {
    switch (error.code) {
      case ApiErrorCode.PAYLOAD_TOO_LARGE:
        return `${fileName} is over 5 MB.`
      case ApiErrorCode.UNSUPPORTED_MEDIA_TYPE:
        return `${fileName} isn’t a JPEG or PNG.`
      case ApiErrorCode.IMAGE_LIMIT_REACHED:
        return `${fileName} wasn’t added. A room can have ${ROOM_IMAGE_MAX} photos.`
      case ApiErrorCode.SERVICE_UNAVAILABLE:
      case ApiErrorCode.TIMEOUT:
      case ApiErrorCode.NETWORK_ERROR:
        return `${fileName} wasn’t saved. The photo service didn’t answer. Try again.`
    }
  }
  return `${fileName} wasn’t saved. ${describeRoomError(error)}`
}

/** True when the failure means the room's version is stale and a reload is the way out. */
export function isStaleRoomError(error: unknown): boolean {
  return isApiError(error) && (error.isVersionConflict || error.code === ApiErrorCode.CONFLICT)
}

/** 404: the room doesn't exist or belongs to another provider (the contract doesn't say which). */
export function isMissingRoomError(error: unknown): boolean {
  return isApiError(error) && error.isNotFound
}

/** Edits (amenities, photos) are allowed only on a live room: drafts are still being set up, archiving rooms are frozen. */
export function canEditRoom(status: string): boolean {
  return status === 'ACTIVE'
}
