import { accountHandlers } from './account'
import { authHandlers } from './auth'
import { bookingHandlers } from './booking'
import { catalogueHandlers } from './catalogue'
import { discountHandlers } from './discounts'
import { ratingsHandlers } from './ratings'
import { searchHandlers } from './search'

/** Every mocked endpoint. */
export const handlers = [...authHandlers, ...accountHandlers, ...catalogueHandlers, ...searchHandlers, ...ratingsHandlers, ...bookingHandlers, ...discountHandlers]
