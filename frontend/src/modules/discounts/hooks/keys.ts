/** Query keys for discounts; any package change refreshes everything under `all`. */
export const discountsKeys = {
  all: ['discounts'] as const,
  packages: ['discounts', 'packages'] as const,
  rooms: ['discounts', 'rooms'] as const,
}
