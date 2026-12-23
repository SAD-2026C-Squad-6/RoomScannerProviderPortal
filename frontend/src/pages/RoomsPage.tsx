import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'

import { AsyncContent } from '@/headless'
import { AddBranchForm, BranchList, BranchPicker, useBranches, useCatalogueReference, type Branch, type BranchFilter } from '@/modules/rooms'
import { Button, PageHeader } from '@/ui'

/** Branches and the rooms guests can book (PP-ROOM-S01–S06). The branch filter lives in the URL. */
export default function RoomsPage() {
  const [params, setParams] = useSearchParams()
  const branches = useBranches()
  const reference = useCatalogueReference()
  const [adding, setAdding] = useState(false)
  const [note, setNote] = useState('')

  const list = branches.data ?? []
  const requested = params.get('branch')
  const filter: BranchFilter = requested && list.some((branch) => branch.id === requested) ? requested : 'all'
  const firstBranch = branches.status === 'success' && list.length === 0
  const formOpen = adding || firstBranch

  const setFilter = (value: BranchFilter) => {
    setNote('')
    setParams(value === 'all' ? {} : { branch: value }, { replace: true })
  }
  const onAdded = (branch: Branch) => {
    setAdding(false)
    setFilter(branch.id)
    setNote(`${branch.name} is added. Now add the rooms guests can book there.`)
  }

  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title="Rooms"
        actions={
          list.length > 0 && (
            <>
              <BranchPicker branches={list} value={filter} onChange={setFilter} />
              <Button
                variant="secondary"
                onClick={() => {
                  setNote('')
                  setAdding(true)
                }}
              >
                Add branch
              </Button>
            </>
          )
        }
      />
      <p role="status" className="m-0 text-sm font-semibold text-sage-800 empty:hidden">
        {note}
      </p>
      <AsyncContent status={branches.status} error={branches.error} onRetry={branches.refetch}>
        {formOpen && (
          <AsyncContent status={reference.status} error={reference.error} onRetry={reference.refetch}>
            <AddBranchForm branches={list} cities={reference.data?.cities ?? []} onAdded={onAdded} onClose={firstBranch ? undefined : () => setAdding(false)} />
          </AsyncContent>
        )}
        {list.length > 0 && <BranchList branches={filter === 'all' ? list : list.filter((branch) => branch.id === filter)} />}
      </AsyncContent>
    </div>
  )
}
