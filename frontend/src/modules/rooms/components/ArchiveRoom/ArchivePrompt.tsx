import { useEffect, useRef } from 'react'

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

/**
 * The confirm, progress and failure lines under an Archive button (design "Rooms": Archive {room}?).
 * Takes focus when it opens or fails, and Escape keeps the room, like InlineConfirm.
 */
export function ArchivePrompt({ roomName, state, onArchive, onKeep, className }: ArchivePromptProps) {
  const box = useRef<HTMLDivElement>(null)
  const line = useRef<HTMLParagraphElement>(null)
  useEffect(() => {
    // Each step replaces the button that was pressed, so focus follows to what replaced it.
    if (state === 'archiving' || state === 'pending') line.current?.focus()
    else if (state !== 'idle') box.current?.focus()
  }, [state])

  if (state === 'idle') return null
  const boxStyles = 'flex flex-wrap items-center justify-between gap-3 rounded-panel px-4 py-3.5 text-sm outline-none focus-visible:outline-2 focus-visible:outline-solid focus-visible:outline-offset-2 focus-visible:outline-ink'
  if (state === 'archiving' || state === 'pending')
    return (
      <p ref={line} tabIndex={-1} role="status" className={cx(boxStyles, 'm-0 bg-sunken', className)}>
        {state === 'archiving' ? (
          <span className="inline-flex items-center gap-2">
            <Spinner size={16} /> Archiving {roomName}…
          </span>
        ) : (
          <span>
            <strong>{roomName} is off sale.</strong> It’s still being archived, and moves to Archived rooms once that’s done.
          </span>
        )}
      </p>
    )
  return (
    <div
      ref={box}
      tabIndex={-1}
      role={state === 'failed' ? 'alert' : 'group'}
      aria-label={state === 'failed' ? undefined : `Archive ${roomName}?`}
      className={cx(boxStyles, 'bg-danger-50', className)}
      onKeyDown={(event) => {
        if (event.key === 'Escape') onKeep()
      }}
    >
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
