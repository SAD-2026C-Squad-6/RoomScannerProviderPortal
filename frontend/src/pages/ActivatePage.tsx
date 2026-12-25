import { useSearchParams } from 'react-router-dom'

import { ActivationStatus } from '@/modules/auth'

export default function ActivatePage() {
  const [params] = useSearchParams()
  return (
    <div className="mx-auto flex w-full max-w-[560px] flex-1 flex-col justify-center">
      <ActivationStatus token={params.get('token')?.trim() || null} />
    </div>
  )
}
