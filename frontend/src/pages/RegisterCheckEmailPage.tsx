import { useLocation } from 'react-router-dom'

import { AuthHero, AuthSplit, authCardColumn, CheckEmail } from '@/modules/auth'

import type { CheckEmailState } from './RegisterPage'

export default function RegisterCheckEmailPage() {
  const state = useLocation().state as CheckEmailState | null
  return (
    <AuthSplit>
      <AuthHero title="List your place in an afternoon." lead="Create the account, then add your branches, rooms and photos." />
      <div className={authCardColumn}>
        <CheckEmail email={typeof state?.email === 'string' ? state.email : null} />
      </div>
    </AuthSplit>
  )
}
