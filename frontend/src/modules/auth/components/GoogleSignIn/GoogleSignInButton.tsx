import { useLocation } from 'react-router-dom'

import { buttonStyles, GoogleIcon } from '@/ui'

import { useGoogleSignInLink } from '../../hooks'
import type { ReturnToState } from '../../returnTo'
import { authCardStyles } from '../authCard.styles'

export interface GoogleSignInButtonProps {
  intent: 'sign-in' | 'sign-up'
}

/**
 * Continue with Google, then the "or" line before the form (PP-REG-U01, LOGIN-U01). A real link:
 * Google sign-in is a full-page visit, not a background request.
 */
export function GoogleSignInButton({ intent }: GoogleSignInButtonProps) {
  const returnTo = (useLocation().state as ReturnToState | null)?.returnTo
  const { href, onClick } = useGoogleSignInLink(intent, returnTo)
  return (
    <>
      <a href={href} onClick={onClick} className={buttonStyles({ variant: 'secondary', size: 'xl', fullWidth: true })}>
        <GoogleIcon />
        {intent === 'sign-up' ? 'Sign up with Google' : 'Continue with Google'}
      </a>
      <div aria-hidden="true" className={authCardStyles.divider}>
        or
      </div>
    </>
  )
}
