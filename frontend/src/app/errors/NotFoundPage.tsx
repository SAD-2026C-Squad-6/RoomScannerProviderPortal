import { Link } from 'react-router-dom'

import { homePath } from '@/config/routes'
import { buttonStyles, PageMessage } from '@/ui'

export function NotFoundPage() {
  return (
    <div className="flex justify-center py-10">
      <PageMessage
        titleAs="h1"
        title="This page doesn’t exist"
        actions={
          <Link to={homePath} className={buttonStyles({ size: 'lg' })}>
            Go to Today
          </Link>
        }
      >
        <p className="m-0">The link may be wrong or out of date.</p>
      </PageMessage>
    </div>
  )
}
