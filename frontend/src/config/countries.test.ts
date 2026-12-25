import { countries, countryForDialCode, dialCodes, findCountry } from './countries'

describe('countries', () => {
  it('names countries in English and sorts them by name', () => {
    expect(findCountry('vn')).toEqual({ code: 'VN', name: 'Vietnam', dialCode: '+84' })
    expect(findCountry('AU')?.dialCode).toBe('+61')
    const names = countries.map((country) => country.name)
    expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b, 'en')))
  })

  it('has unique codes and well-formed dial codes', () => {
    expect(new Set(countries.map((country) => country.code)).size).toBe(countries.length)
    for (const country of countries) expect(country.dialCode).toMatch(/^\+\d{1,3}$/)
    expect(countries.length).toBeGreaterThan(230)
  })

  it('looks up dial codes', () => {
    expect(dialCodes.has('+66')).toBe(true)
    expect(dialCodes.has('+999')).toBe(false)
    expect(countryForDialCode('+855')?.code).toBe('KH')
    expect(findCountry(undefined)).toBeUndefined()
  })
})
