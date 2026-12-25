import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'

import { AsyncContent } from '@/headless'
import { useCatalogueReference } from '@/modules/rooms'
import { filtersFromParams, filtersToParams, SearchFiltersForm, SearchResults, useSearch, type SearchFilters } from '@/modules/search'
import { PageHeader } from '@/ui'

function countText(count: number, more: boolean): string {
  if (count === 0) return 'No places match.'
  const places = count === 1 ? '1 place' : `${count} places`
  return more ? `${places} so far; more load as you scroll.` : `${places} match.`
}

/** See listings as guests find them in Customer Portal search (PP-SEARCH-S01–S02, M01–M02). Filters live in the URL. */
export default function SearchPage() {
  const [params, setParams] = useSearchParams()
  const filters = filtersFromParams(params)
  const reference = useCatalogueReference()
  const results = useSearch(filters)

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
      <PageHeader title="Search" description="See your places the way guests find them in search, with their ratings." />
      <AsyncContent status={reference.status} error={reference.error} onRetry={reference.refetch}>
        {reference.data && <SearchFiltersForm key={formVersion} filters={filters} reference={reference.data} onApply={apply} />}
      </AsyncContent>
      {/* Always present, so each new count is read out. */}
      <p role="status" className="m-0 text-sm font-semibold empty:hidden">
        {results.status === 'success' ? countText(results.items.length, results.hasMore) : results.status === 'loading' ? 'Searching…' : ''}
      </p>
      <AsyncContent status={results.status} error={results.error} onRetry={results.refetch}>
        <SearchResults
          results={results.items}
          hasMore={results.hasMore}
          loadingMore={results.loadingMore}
          loadMoreFailed={Boolean(results.loadMoreError)}
          onLoadMore={results.loadMore}
        />
      </AsyncContent>
    </div>
  )
}
