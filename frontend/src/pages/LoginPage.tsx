import { AuthHero, AuthSplit, authCardColumn, GoogleSignInButton, LoginForm } from '@/modules/auth'

export default function LoginPage() {
  return (
    <AuthSplit>
      <AuthHero title="Every room, every night, in one place." lead="Built for homestays and small hotels." />
      <div className={authCardColumn}>
        <LoginForm before={<GoogleSignInButton intent="sign-in" />} />
      </div>
    </AuthSplit>
  )
}
