import { Button, Notice } from '@/ui'

import type { ConflictNoticeProps } from './types'

/**
 * Someone saved first (409 with a stale version). Nothing was overwritten; the host reloads the
 * latest version and makes the change again (design "Errors", Saving a form).
 */
export function ConflictNotice({ subject, onReload, reloading }: ConflictNoticeProps) {
  return (
    <Notice
      tone="warning"
      actions={
        <Button size="lg" onClick={onReload} loading={reloading} loadingText="Loading…">
          Load latest version
        </Button>
      }
    >
      <p className="m-0">
        <strong>{`Someone saved this ${subject} while you were editing.`}</strong> Your changes aren’t saved. Load the latest version, then make your
        change again.
      </p>
    </Notice>
  )
}
