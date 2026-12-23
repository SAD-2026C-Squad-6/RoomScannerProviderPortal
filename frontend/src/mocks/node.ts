/** Mock API for tests: `mockServer.use(...)` to override one endpoint inside a test. */
import { setupServer } from 'msw/node'

import { handlers } from './handlers'

export const mockServer = setupServer(...handlers)
