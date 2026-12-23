import { useSearchParams } from 'react-router-dom'

import { AsyncContent } from '@/headless'
import { useCatalogueReference } from '@/modules/rooms'
import { filtersFromParams, filtersToParams, SearchFiltersForm, SearchResults, useSearch, type SearchFilters } from '@/modules/search'
import { PageHeader } from '@/ui'

/** See listings as guests find them in Customer Portal search (PP-SEARCH-S01–S02, M01–M02). Filters live in the URL. */
export default function SearchPage() {
  const [params, setParams] = useSearchParams()
  const filters = filtersFromParams(params)
  const reference = useCatalogueReference()
  const results = useSearch(filters)
  const apply = (next: SearchFilters) => setParams(filtersToParams(next))

  return (
    <div className="flex flex-col gap-6">
      <PageHeader title="Search" description="See your places the way guests find them in search, with their ratings." />
      <AsyncContent status={reference.status} error={reference.error} onRetry={reference.refetch}>
        {reference.data && <SearchFiltersForm key={params.toString()} filters={filters} reference={reference.data} onApply={apply} />}
      </AsyncContent>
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
