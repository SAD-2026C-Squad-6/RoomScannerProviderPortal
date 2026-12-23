import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'

import App from '@/App'
import { API_MOCK } from '@/config/env'
import { AppStateProvider } from '@/state'
import './index.css'

async function start() {
  // The mock backend is loaded only in mock mode, so real builds never include it.
  if (API_MOCK) await import('@/mocks/browser').then(({ startMockApi }) => startMockApi())

  createRoot(document.getElementById('root')!).render(
    <StrictMode>
      <AppStateProvider>
        <BrowserRouter>
          <App />
        </BrowserRouter>
      </AppStateProvider>
    </StrictMode>,
  )
}

void start()
