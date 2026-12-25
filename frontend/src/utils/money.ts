/** Money in whole minor units, as the contract sends it ({ amount, currency }). */
export interface MoneyValue {
  amount: number
  currency: string
}

const formatters = new Map<string, Intl.NumberFormat>()

function formatter(currency: string): Intl.NumberFormat {
  let format = formatters.get(currency)
  if (!format) {
    format = new Intl.NumberFormat('en-US', { style: 'currency', currency })
    formatters.set(currency, format)
  }
  return format
}

/** Digits after the decimal point: 2 for USD and AUD, 0 for VND. */
export function minorDigits(currency: string): number {
  return formatter(currency).resolvedOptions().maximumFractionDigits ?? 2
}

/**
 * "$155.56", "$40" (no ".00" on whole amounts), "₫450,000". With `display: 'code'`, "USD 200",
 * for prices where the currency must be explicit.
 */
export function formatMoney({ amount, currency }: MoneyValue, { display = 'symbol' }: { display?: 'symbol' | 'code' } = {}): string {
  const digits = minorDigits(currency)
  const major = amount / 10 ** digits
  const whole = Number.isInteger(major)
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency,
    currencyDisplay: display,
    minimumFractionDigits: whole ? 0 : digits,
    maximumFractionDigits: digits,
  }).format(major)
}

/**
 * A typed price ("45", "155.5", "1,200") in minor units; null when it isn't a plain amount or has
 * more decimals than the currency allows.
 */
export function parseMoney(text: string, currency: string): number | null {
  const value = text.trim().replace(/,/g, '')
  const digits = minorDigits(currency)
  const pattern = digits === 0 ? /^\d+$/ : new RegExp(`^\\d+(\\.\\d{1,${digits}})?$`)
  if (!pattern.test(value)) return null
  const [whole, fraction = ''] = value.split('.')
  return Number(whole) * 10 ** digits + Number(fraction.padEnd(digits, '0') || '0')
}
