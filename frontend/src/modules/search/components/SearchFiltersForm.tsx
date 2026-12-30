import { useMemo } from 'react'

import { amenityLabels, branchCountryNames, roomTypeLabels } from '@/config/reference'
import { ChipMultiSelect, SearchableSelect, Select, type SearchableOption, type SelectOption } from '@/headless'
import type { Amenity, CatalogueReference, ProviderCategory, RoomType } from '@/modules/rooms'
import { Button, cardStyles, TextField } from '@/ui'
import { cx } from '@/utils/cx'

import { useSearchFiltersForm } from '../hooks'
import type { SearchFilters } from '../types'

export interface SearchFiltersFormProps {
  filters: SearchFilters
  reference: CatalogueReference
  onApply: (filters: SearchFilters) => void
}

/** Keyword, city, category and at least four service filters (PP-SEARCH-S01); amenities match any (OR, M01). */
export function SearchFiltersForm({ filters, reference, onApply }: SearchFiltersFormProps) {
  const { form, clear } = useSearchFiltersForm(filters, onApply)
  const { values, errors } = form

  const cityOptions = useMemo<SearchableOption<string>[]>(
    () => reference.cities.map((city) => ({ value: city.id, label: city.name, description: branchCountryNames[city.country], keywords: branchCountryNames[city.country] })),
    [reference.cities],
  )
  const categoryOptions = useMemo<SelectOption<ProviderCategory | 'any'>[]>(
    () => [{ value: 'any', label: 'Any category' }, ...reference.providerCategories.map((category) => ({ value: category, label: category }))],
    [reference.providerCategories],
  )
  const roomTypeOptions = useMemo<SelectOption<RoomType | 'any'>[]>(
    () => [{ value: 'any', label: 'Any room type' }, ...reference.roomTypes.map((type) => ({ value: type, label: roomTypeLabels[type] }))],
    [reference.roomTypes],
  )
  const amenityOptions = useMemo(
    () => reference.amenities.map((amenity) => ({ value: amenity.code, label: amenity.label || amenityLabels[amenity.code] })),
    [reference.amenities],
  )

  return (
    <form
      role="search"
      aria-label="Search listings"
      noValidate
      onSubmit={form.handleSubmit}
      className={cx(cardStyles.base, cardStyles.variants.raised, cardStyles.padding.lg, 'flex flex-col gap-4')}
    >
      <div className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-4">
        <TextField className="sm:col-span-2" label="Keyword" type="search" maxLength={100} placeholder="Provider name, category, room type or amenity" {...form.input('term')} />
        <SearchableSelect
          label="City"
          id={form.idOf('cityId')}
          options={cityOptions}
          value={values.cityId}
          onChange={(cityId) => form.setValue('cityId', cityId)}
          placeholder="Any city"
          emptyText="Search covers these cities only."
        />
        <Select label="Category" variant="field" options={categoryOptions} value={values.category} onChange={(category) => form.setValue('category', category)} />
        <Select label="Room type" variant="field" options={roomTypeOptions} value={values.roomType} onChange={(roomType) => form.setValue('roomType', roomType)} />
        <TextField label="Check-in" type="date" error={errors.checkIn} {...form.input('checkIn')} />
        <TextField label="Check-out" type="date" error={errors.checkOut} {...form.input('checkOut')} />
        <TextField label="Guests" type="number" inputMode="numeric" min={1} error={errors.guests} {...form.input('guests')} />
      </div>
      <ChipMultiSelect<Amenity>
        legend="Amenities"
        hint="Shows rooms with any of the ones picked."
        options={amenityOptions}
        value={values.amenities}
        onChange={(amenities) => form.setValue('amenities', amenities)}
      />
      <div className="flex flex-wrap gap-2.5 border-t-2 border-dotted border-ink pt-4">
        <Button type="submit">Search</Button>
        <Button variant="secondary" onClick={clear}>
          Clear filters
        </Button>
      </div>
    </form>
  )
}
