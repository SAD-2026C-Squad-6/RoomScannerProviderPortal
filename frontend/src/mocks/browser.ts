/** Mock mode in the browser (VITE_API_MOCK=true): a service worker answers /api calls. */
import { setupWorker } from 'msw/browser'

import { handlers } from './handlers'

export async function startMockApi(): Promise<void> {
  const worker = setupWorker(...handlers)
  await worker.start({
    quiet: true,
    // Only API calls are mocked; fonts, Vite modules and images go to the network as usual.
    onUnhandledFrame: 'bypass',
  })
  console.info('[mock api] RoomScanner is using mock data. See src/mocks/README.md for test accounts.')
}
