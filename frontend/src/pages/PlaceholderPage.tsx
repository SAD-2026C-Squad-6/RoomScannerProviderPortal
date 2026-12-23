import { EmptyState, PageHeader } from '@/ui'

/** Stand-in for a page whose module isn't built yet, so navigation works end to end. */
export function PlaceholderPage({ title, description }: { title: string; description: string }) {
  return (
    <>
      <PageHeader title={title} />
      <EmptyState title="This page is on its way." description={description} />
    </>
  )
}
