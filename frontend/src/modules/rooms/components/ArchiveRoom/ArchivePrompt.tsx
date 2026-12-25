import { Button, Spinner } from '@/ui'
import { cx } from '@/utils/cx'

import type { ArchiveState } from '../../hooks'

export interface ArchivePromptProps {
  roomName: string
  state: ArchiveState
  onArchive: () => void
  onKeep: () => void
  className?: string
}

/** The confirm, progress and failure lines under an Archive button (design "Rooms": Archive {room}?). */
export function ArchivePrompt({ roomName, state, onArchive, onKeep, className }: ArchivePromptProps) {
  if (state === 'idle') return null
  const box = 'flex flex-wrap items-center justify-between gap-3 rounded-panel px-4 py-3.5 text-sm'
  if (state === 'archiving')
    return (
      <p role="status" className={cx(box, 'm-0 bg-sunken', className)}>
        <span className="inline-flex items-center gap-2">
          <Spinner size={16} /> Archiving {roomName}…
        </span>
      </p>
    )
  return (
    <div role={state === 'failed' ? 'alert' : 'group'} aria-label={state === 'failed' ? undefined : `Archive ${roomName}?`} className={cx(box, 'bg-danger-50', className)}>
      <span>
        {state === 'failed' ? (
          <>
            <strong>{roomName} couldn’t be archived.</strong> It’s still on sale. Try again in a moment.
          </>
        ) : (
          <>
            <strong>Archive {roomName}?</strong> Guests will no longer see it or be able to book it. Bookings already made stay as they are.
          </>
        )}
      </span>
      <span className="flex flex-wrap gap-2">
        <Button variant="danger" size="md" onClick={onArchive}>
          {state === 'failed' ? 'Try again' : 'Archive room'}
        </Button>
        <Button variant="secondary" size="md" onClick={onKeep}>
          Keep it
        </Button>
      </span>
    </div>
  )
}
