import { Card } from '@/ui'

import type { Branch } from '../../types'

export interface BranchListProps {
  branches: readonly Branch[]
}

const countryName = { VN: 'Vietnam', AU: 'Australia' } as const

/** The provider's branches: name, city and the address guests arrive at. */
export function BranchList({ branches }: BranchListProps) {
  return (
    <ul aria-label="Branches" className="m-0 grid list-none gap-3 p-0 sm:grid-cols-2 lg:grid-cols-3">
      {branches.map((branch) => (
        <Card as="li" key={branch.id} variant="flat" padding="sm" className="flex flex-col gap-1">
          <h3 className="m-0 text-[17px] font-bold">{branch.name}</h3>
          <p className="m-0 text-sm text-ink-2">
            {branch.cityName}, {countryName[branch.country]}
          </p>
          <p className="m-0 text-sm text-ink-3">{branch.address}</p>
        </Card>
      ))}
    </ul>
  )
}
