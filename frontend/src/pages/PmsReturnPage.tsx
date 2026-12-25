import { useSearchParams } from 'react-router-dom'

import { PmsReturnPanel } from '@/modules/profile'

/** Where the payment page sends the host back (`?status=success|cancelled`; PP-PMS-S01). */
export default function PmsReturnPage() {
  const [params] = useSearchParams()
  return <PmsReturnPanel outcome={params.get('status') === 'cancelled' ? 'cancelled' : 'success'} />
}
