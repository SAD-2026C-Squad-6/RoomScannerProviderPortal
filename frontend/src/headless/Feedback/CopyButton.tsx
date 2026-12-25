import { useEffect, useState } from 'react'

import { Button, type ButtonProps } from '@/ui'

export interface CopyButtonProps extends Omit<ButtonProps, 'onClick' | 'children'> {
  text: string
  label?: string
  copiedLabel?: string
}

/** Copies text (a support reference) and says so for two seconds. */
export function CopyButton({ text, label = 'Copy reference', copiedLabel = 'Copied', variant = 'secondary', size = 'lg', ...button }: CopyButtonProps) {
  const [copied, setCopied] = useState(false)
  useEffect(() => {
    if (!copied) return
    const timer = setTimeout(() => setCopied(false), 2000)
    return () => clearTimeout(timer)
  }, [copied])

  return (
    <Button
      {...button}
      variant={variant}
      size={size}
      onClick={() => {
        void navigator.clipboard?.writeText(text).then(
          () => setCopied(true),
          () => setCopied(false),
        )
      }}
    >
      <span aria-live="polite">{copied ? copiedLabel : label}</span>
    </Button>
  )
}
