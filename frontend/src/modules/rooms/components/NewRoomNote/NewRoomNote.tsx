import { cx } from '@/utils/cx'

import type { NewRoomProgress } from '../../hooks'
import { photosText } from '../../format'
import type { Branch } from '../../types'

export interface NewRoomNoteProps {
  progress: NewRoomProgress
  branches: readonly Branch[]
}

/** One line per room under the page title, saying where a just-saved room is (design "Success: New room"). */
export function NewRoomNote({ progress, branches }: NewRoomNoteProps) {
  const { room } = progress
  const at = branches.find((branch) => branch.id === room.branchId)?.name
  const where = at ? ` at ${at}` : ''
  let text: string
  switch (progress.stage) {
    case 'setting-up':
      text = `${room.name} is saved. It goes on sale once its price and units are accepted…`
      break
    case 'adding-photos':
      text = `${room.name} is on sale${where}. Adding photos (${progress.done + 1} of ${progress.total})…`
      break
    case 'on-sale': {
      const added = progress.photosAdded > 0 ? ` with ${photosText(progress.photosAdded)}.` : '. Add photos so guests can see it.'
      const failed = progress.photosFailed.length > 0 ? ` ${progress.photosFailed.join(', ')} couldn’t be added; add them on the room’s page.` : ''
      text = `${room.name} is on sale${where}${added}${failed}`
      break
    }
    case 'refused':
      text = `${room.name} isn’t on sale. ${room.statusReason ?? 'Its price or units were refused.'}`
      break
    default:
      text = `${room.name} is saved and still being set up. Check back in a minute${progress.photosLeft > 0 ? ', then add its photos on the room’s page' : ''}.`
  }
  return <span className={cx('block', progress.stage === 'refused' && 'text-danger')}>{text}</span>
}
