import { filtersFromParams, filtersToParams } from './filterParams'

describe('search filters in the URL', () => {
  it('round-trips every filter, amenities repeated', () => {
    const filters = {
      term: 'garden',
      cityId: 'VN-DL',
      category: 'Hotel' as const,
      roomType: 'DOUBLE' as const,
      amenities: ['KITCHEN' as const, 'PETS_ALLOWED' as const],
      checkIn: '2027-04-12',
      checkOut: '2027-04-15',
      guests: 2,
    }
    const params = filtersToParams(filters)
    expect(params.getAll('amenity')).toEqual(['KITCHEN', 'PETS_ALLOWED'])
    expect(filtersFromParams(params)).toEqual(filters)
  })

  it('drops values that aren’t valid instead of sending them', () => {
    const filters = filtersFromParams(new URLSearchParams('category=Castle&roomType=SUITE&amenity=SPA&amenity=KITCHEN&checkIn=2027-04-15&checkOut=2027-04-12&guests=0'))
    expect(filters).toEqual({
      cityId: undefined,
      term: undefined,
      category: undefined,
      roomType: undefined,
      amenities: ['KITCHEN'],
      checkIn: undefined,
      checkOut: undefined,
      guests: undefined,
    })
  })
})
