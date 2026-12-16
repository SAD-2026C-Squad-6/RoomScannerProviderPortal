/**
 * Global state layer (FE-L05). React's useReducer + useContext, one context pair per slice.
 * Read and update it only through hooks: module hooks import from '@/state'; UI goes through
 * those module hooks (enforced by lint).
 */
export { AppStateProvider } from './AppStateProvider'
export * from './session'
