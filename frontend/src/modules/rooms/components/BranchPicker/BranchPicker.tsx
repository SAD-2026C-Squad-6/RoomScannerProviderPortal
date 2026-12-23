import { useMemo } from 'react'

import { Select, type SelectOption } from '@/headless'

import type { Branch } from '../../types'

/** "all" shows every branch. */
export type BranchFilter = 'all' | (string & {})

export interface BranchPickerProps {
  branches: readonly Branch[]
  value: BranchFilter
  onChange: (value: BranchFilter) => void
  /** Rooms per branch id, shown beside each name once known. */
  roomCounts?: Readonly<Record<string, number>>
}

const rooms = (count: number | undefined) => (count === undefined ? undefined : count === 1 ? '1 room' : `${count} rooms`)

/** The design's "Branch ▾" pill: all branches, or one. */
export function BranchPicker({ branches, value, onChange, roomCounts }: BranchPickerProps) {
  const options = useMemo<SelectOption<BranchFilter>[]>(() => {
    const total = roomCounts ? Object.values(roomCounts).reduce((sum, count) => sum + count, 0) : undefined
    return [
      { value: 'all', label: 'All branches', description: rooms(total) },
      ...branches.map((branch) => ({ value: branch.id, label: branch.name, description: rooms(roomCounts ? (roomCounts[branch.id] ?? 0) : undefined) })),
    ]
  }, [branches, roomCounts])
  return <Select label="Branch" variant="pill" align="right" options={options} value={value} onChange={onChange} placeholder="All branches" />
}
