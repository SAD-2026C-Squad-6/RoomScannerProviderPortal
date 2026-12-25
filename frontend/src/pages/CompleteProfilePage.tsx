import { useNavigate } from 'react-router-dom'

import { paths } from '@/config/routes'
import { AuthHero, AuthSplit, authCardColumn, CompleteProfileForm } from '@/modules/auth'

export default function CompleteProfilePage() {
  const navigate = useNavigate()
  return (
    <AuthSplit>
      <AuthHero title="List your place in an afternoon." lead="Create the account, then add your branches, rooms and photos." />
      <div className={authCardColumn}>
        <CompleteProfileForm onCancel={() => navigate(paths.register, { replace: true })} />
      </div>
    </AuthSplit>
  )
}
