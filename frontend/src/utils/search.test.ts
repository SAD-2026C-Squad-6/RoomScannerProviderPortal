import { matchesSearch, normalizeSearchText } from './search'

describe('normalizeSearchText', () => {
  it('drops accents, case and extra spaces', () => {
    expect(normalizeSearchText('  Đà   Lạt ')).toBe('da lat')
    expect(normalizeSearchText('Hồ Chí Minh')).toBe('ho chi minh')
    expect(normalizeSearchText('Côte d’Ivoire')).toBe('cote d’ivoire')
  })
})

describe('matchesSearch', () => {
  it('matches every query word anywhere in the texts', () => {
    expect(matchesSearch('lat da', 'Đà Lạt')).toBe(true)
    expect(matchesSearch('viet +84', 'Vietnam', '+84')).toBe(true)
  })

  it('fails when a word is missing', () => {
    expect(matchesSearch('hanoi', 'Đà Lạt')).toBe(false)
  })

  it('matches everything for a blank query and skips empty texts', () => {
    expect(matchesSearch('  ', 'anything')).toBe(true)
    expect(matchesSearch('vn', null, undefined, 'VN')).toBe(true)
  })
})
