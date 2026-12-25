/**
 * Layer rules checked against the source tree, so the acceptance criteria have tests and not
 * only lint rules (.oxlintrc.json enforces the same rules while editing):
 * - State management: "no store access from UI files" (FE-L05).
 * - HTTP library: "services never call fetch directly" (FE-S03): only src/shared/http may.
 */

/** UI layers: pages, module components, the shell, headless and (future) ui/ and app/ folders. */
const uiSources = import.meta.glob<string>(
  [
    '/src/App.tsx',
    '/src/pages/**/*.{ts,tsx}',
    '/src/modules/*/components/**/*.{ts,tsx}',
    '/src/headless/**/*.{ts,tsx}',
    '/src/ui/**/*.{ts,tsx}',
    '/src/app/**/*.{ts,tsx}',
    // Vite needs literal patterns here, so the test exclusions are repeated in both globs.
    '!/src/**/*.test.{ts,tsx}',
    '!/src/test/**',
  ],
  { query: '?raw', import: 'default', eager: true },
)

const nonHttpSources = import.meta.glob<string>(['/src/**/*.{ts,tsx}', '!/src/shared/http/**', '!/src/**/*.test.{ts,tsx}', '!/src/test/**'], {
  query: '?raw',
  import: 'default',
  eager: true,
})

function stripComments(source: string): string {
  return source.replace(/\/\*[\s\S]*?\*\//g, '').replace(/(^|[^:])\/\/.*$/gm, '$1')
}

/** Static or dynamic imports of the global state layer, by alias or relative path. */
const STATE_IMPORT = /(?:\bfrom|\bimport)\s*\(?\s*['"](?:@\/state|(?:\.{1,2}\/)+state)(?:\/[^'"]*)?['"]/

/** Direct network access: fetch(), window/globalThis.fetch, XMLHttpRequest. */
const DIRECT_NETWORK = /(?<![\w$.])fetch\s*\(|\b(?:window|globalThis|self)\.fetch\b|\bXMLHttpRequest\b/

function violations(sources: Record<string, string>, pattern: RegExp): string[] {
  return Object.entries(sources)
    .filter(([, source]) => pattern.test(stripComments(source)))
    .map(([path]) => path)
}

describe('architecture: no store access from UI files', () => {
  it('finds UI files to check', () => {
    expect(Object.keys(uiSources)).toContain('/src/App.tsx')
  })

  it('UI files never import the global state layer', () => {
    expect(violations(uiSources, STATE_IMPORT)).toEqual([])
  })

  it('detects the import forms it guards against', () => {
    expect(STATE_IMPORT.test(`import { useSession } from '@/state'`)).toBe(true)
    expect(STATE_IMPORT.test(`import { sessionBridge } from '@/state/session/sessionBridge'`)).toBe(true)
    expect(STATE_IMPORT.test(`import { x } from '../../state'`)).toBe(true)
    expect(STATE_IMPORT.test(`const m = await import('@/state')`)).toBe(true)
    expect(STATE_IMPORT.test(`import { useSession } from '@/modules/auth'`)).toBe(false)
    expect(STATE_IMPORT.test(`import { x } from './statement'`)).toBe(false)
  })
})

describe('architecture: no direct fetch outside the shared HTTP client', () => {
  it('finds source files to check', () => {
    expect(Object.keys(nonHttpSources).length).toBeGreaterThan(0)
  })

  it('no file outside src/shared/http calls fetch or XMLHttpRequest', () => {
    expect(violations(nonHttpSources, DIRECT_NETWORK)).toEqual([])
  })

  it('detects the call forms it guards against', () => {
    expect(DIRECT_NETWORK.test(`await fetch('/api/v1/rooms')`)).toBe(true)
    expect(DIRECT_NETWORK.test(`window.fetch(url)`)).toBe(true)
    expect(DIRECT_NETWORK.test(`new XMLHttpRequest()`)).toBe(true)
    expect(DIRECT_NETWORK.test(`refetch()`)).toBe(false)
    expect(DIRECT_NETWORK.test(`http.get(url) // re-fetch until ACTIVE`)).toBe(false)
    expect(DIRECT_NETWORK.test(stripComments(`http.get(url) // fetch() is banned here`))).toBe(false)
  })
})

const appSources = import.meta.glob<string>(['/src/**/*.{ts,tsx}', '!/src/mocks/**', '!/src/main.tsx', '!/src/**/*.test.{ts,tsx}', '!/src/test/**'], {
  query: '?raw',
  import: 'default',
  eager: true,
})

/** Imports of the mock backend, by alias or relative path. */
const MOCKS_IMPORT = /(?:\bfrom|\bimport)\s*\(?\s*['"](?:@\/mocks|(?:\.{1,2}\/)+mocks)(?:\/[^'"]*)?['"]/

describe('architecture: the mock backend stays out of the app', () => {
  it('only main.tsx and tests import src/mocks', () => {
    expect(violations(appSources, MOCKS_IMPORT)).toEqual([])
  })

  it('detects the import forms it guards against', () => {
    expect(MOCKS_IMPORT.test(`await import('@/mocks/browser')`)).toBe(true)
    expect(MOCKS_IMPORT.test(`import { db } from '../../mocks'`)).toBe(true)
    expect(MOCKS_IMPORT.test(`import { x } from '@/modules/mockups'`)).toBe(false)
  })
})
