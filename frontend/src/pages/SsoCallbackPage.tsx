import { useSearchParams } from 'react-router-dom'

import { GoogleCallback } from '@/modules/auth'

export default function SsoCallbackPage() {
  const [params] = useSearchParams()
  return (
    <div className="mx-auto flex w-full max-w-[560px] flex-1 flex-col justify-center">
      <GoogleCallback code={params.get('code')} providerError={params.get('error')} returnedState={params.get('state')} />
    </div>
  )
}
