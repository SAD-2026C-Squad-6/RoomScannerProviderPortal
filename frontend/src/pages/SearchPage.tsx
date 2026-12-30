import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'

import { paths } from '@/config/routes'
import { AsyncContent } from '@/headless'
import { useProfile } from '@/modules/profile'
import { useCatalogueReference } from '@/modules/rooms'
import { filtersFromParams, filtersToParams, SearchFiltersForm, SearchResults, useSearch, type SearchFilters } from '@/modules/search'
import { buttonStyles, EmptyState, PageHeader } from '@/ui'

function countText(count: number, more: boolean): string {
  if (count === 0) return 'No rooms match.'
  if (more) return `${count} rooms so far; more load as you scroll.`
  return count === 1 ? '1 room matches.' : `${count} rooms match.`
}

/** The host's own rooms as guests find them in Customer Portal search (PP-SEARCH-S01–S02, M01–M02). Filters live in the URL. */
export default function SearchPage() {
  const [params, setParams] = useSearchParams()
  const filters = filtersFromParams(params)
  const reference = useCatalogueReference()
  const search = useSearch(filters)
  const profile = useProfile()
  // Search only knows hosts whose profile names a type of place, whatever the filters
  const needsCategory = !search.result && profile.data?.category === null

  // The form starts again from the URL only when the URL changed elsewhere (back, a link): after
  // its own Search it stays, so keyboard focus stays on the button that was pressed.
  const paramKey = params.toString()
  const [seen, setSeen] = useState(paramKey)
  const [applied, setApplied] = useState(paramKey)
  const [formVersion, setFormVersion] = useState(0)
  if (paramKey !== seen) {
    setSeen(paramKey)
    if (paramKey !== applied) setFormVersion((version) => version + 1)
  }
  const apply = (next: SearchFilters) => {
    const nextParams = filtersToParams(next)
    setApplied(nextParams.toString())
    setParams(nextParams)
  }

  return (
    <div className="flex flex-col gap-6">
      <PageHeader title="Search" description="See your rooms the way guests find them in search, with your rating." />
      <AsyncContent status={reference.status} error={reference.error} onRetry={reference.refetch}>
        {reference.data && <SearchFiltersForm key={formVersion} filters={filters} reference={reference.data} onApply={apply} />}
      </AsyncContent>
      {/* Always present, so each new count is read out. */}
      <p role="status" className="m-0 text-sm font-semibold empty:hidden">
        {search.status === 'success' ? countText(search.result?.rooms.length ?? 0, search.hasMore) : search.status === 'loading' ? 'Searching…' : ''}
      </p>
      <AsyncContent status={search.status} error={search.error} onRetry={search.refetch}>
        {needsCategory ? (
          <EmptyState
            title="Choose your type of place first"
            description="Guests can’t find your rooms until your profile says what you run, such as a hotel or a homestay."
            action={
              <Link to={paths.profile} className={buttonStyles({ variant: 'secondary' })}>
                Go to your profile
              </Link>
            }
          />
        ) : (
          <SearchResults
            result={search.result}
            hasMore={search.hasMore}
            loadingMore={search.loadingMore}
            loadMoreFailed={Boolean(search.loadMoreError)}
            onLoadMore={search.loadMore}
          />
        )}
      </AsyncContent>
    </div>
  )
}
