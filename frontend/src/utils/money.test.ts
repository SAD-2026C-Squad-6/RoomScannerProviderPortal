import { formatMoney, minorDigits, parseMoney } from './money'

describe('money', () => {
  it('knows each currency’s minor units', () => {
    expect(minorDigits('USD')).toBe(2)
    expect(minorDigits('VND')).toBe(0)
  })

  it('formats without .00 on whole amounts', () => {
    expect(formatMoney({ amount: 15556, currency: 'USD' })).toBe('$155.56')
    expect(formatMoney({ amount: 4000, currency: 'USD' })).toBe('$40')
    expect(formatMoney({ amount: 15550, currency: 'USD' })).toBe('$155.50')
    expect(formatMoney({ amount: 450000, currency: 'VND' })).toBe('₫450,000')
  })

  it('can name the currency instead of using its symbol', () => {
    expect(formatMoney({ amount: 20000, currency: 'USD' }, { display: 'code' })).toBe('USD\u00a0200')
  })

  it('parses typed prices into minor units', () => {
    expect(parseMoney('45', 'USD')).toBe(4500)
    expect(parseMoney(' 155.5 ', 'USD')).toBe(15550)
    expect(parseMoney('1,200.05', 'USD')).toBe(120005)
    expect(parseMoney('450000', 'VND')).toBe(450000)
  })

  it('refuses what isn’t a plain amount', () => {
    expect(parseMoney('', 'USD')).toBeNull()
    expect(parseMoney('-5', 'USD')).toBeNull()
    expect(parseMoney('4.555', 'USD')).toBeNull()
    expect(parseMoney('12.5', 'VND')).toBeNull()
    expect(parseMoney('abc', 'USD')).toBeNull()
  })
})
