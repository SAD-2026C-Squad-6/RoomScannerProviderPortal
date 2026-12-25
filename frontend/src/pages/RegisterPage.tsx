import { useNavigate } from 'react-router-dom'

import { paths } from '@/config/routes'
import { AuthHero, AuthSplit, authCardColumn, GoogleSignInButton, RegisterForm } from '@/modules/auth'

export interface CheckEmailState {
  email?: string
}

export default function RegisterPage() {
  const navigate = useNavigate()
  return (
    <AuthSplit>
      <AuthHero title="List your place in an afternoon." lead="Create the account, then add your branches, rooms and photos." />
      <div className={authCardColumn}>
        <RegisterForm
          before={<GoogleSignInButton intent="sign-up" />}
          onRegistered={(email) => navigate(paths.registerCheckEmail, { state: { email } satisfies CheckEmailState })}
        />
      </div>
    </AuthSplit>
  )
}
