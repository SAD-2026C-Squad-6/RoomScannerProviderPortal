import { Route, Routes } from 'react-router-dom'

import HomePage from '@/pages/HomePage'
import NotFoundPage from '@/pages/NotFoundPage'
import RoomsPage from '@/pages/RoomsPage'

/**
 * App shell: layout and route config. Module routes (auth, profile, rooms, ...) get
 * registered here as the modules under src/modules are built.
 */
export default function App() {
  return (
    <Routes>
      <Route path="/" element={<HomePage />} />
      <Route path="/rooms" element={<RoomsPage />} />
      <Route path="/rooms/:roomId" element={<RoomsPage />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  )
}
