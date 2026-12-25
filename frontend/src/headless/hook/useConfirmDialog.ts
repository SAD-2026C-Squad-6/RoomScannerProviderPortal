import { useCallback, useState } from 'react'

export interface ConfirmDialogState {
  isOpen: boolean
  pending: boolean
  error: string | null
  open: () => void
  close: () => void
  confirm: (action: () => Promise<unknown>) => Promise<void>
}


export function useConfirmDialog(toMessage: (error: unknown) => string): ConfirmDialogState {
  const [isOpen, setOpen] = useState(false)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const open = useCallback(() => {
    setError(null)
    setOpen(true)
  }, [])

  const close = useCallback(() => {
    if (pending) return 
    setOpen(false)
    setError(null)
  }, [pending])

  const confirm = useCallback(
    async (action: () => Promise<unknown>) => {
      setPending(true)
      setError(null)
      try {
        await action()
        setOpen(false)
      } catch (e) {
        setError(toMessage(e))
      } finally {
        setPending(false)
      }
    },
    [toMessage],
  )

  return { isOpen, pending, error, open, close, confirm }
}
