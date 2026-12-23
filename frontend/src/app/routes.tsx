import type { RouteObject } from 'react-router-dom'

import { paths, routePatterns } from '@/config/routes'

import { RouteErrorPage } from './errors/RouteErrorPage'
import { NotFoundPage } from './errors/NotFoundPage'
import { AppLayout } from './layouts/AppLayout'
import { AuthLayout } from './layouts/AuthLayout'
import { RootLayout, type RouteHandle } from './layouts/RootLayout'

/** Pages load on demand, so the sign-in pages stay light (context §8.1). */
function page(load: () => Promise<{ default: React.ComponentType }>, title: string): Pick<RouteObject, 'lazy' | 'handle'> {
  return { lazy: () => load().then((module) => ({ Component: module.default })), handle: { title } satisfies RouteHandle }
}

export const routes: RouteObject[] = [
  {
    element: <RootLayout />,
    errorElement: <RouteErrorPage />,
    children: [
      {
        element: <AuthLayout />,
        errorElement: <RouteErrorPage />,
        children: [
          { path: paths.login, ...page(() => import('@/pages/LoginPage'), 'Sign in') },
          { path: paths.register, ...page(() => import('@/pages/RegisterPage'), 'Create a host account') },
          { path: paths.registerCheckEmail, ...page(() => import('@/pages/RegisterCheckEmailPage'), 'Check your email') },
          { path: paths.completeProfile, ...page(() => import('@/pages/CompleteProfilePage'), 'Finish setting up') },
        ],
      },
      {
        // Activation and the Google return work whether or not someone is signed in on this device.
        element: <AuthLayout guestOnly={false} />,
        errorElement: <RouteErrorPage />,
        children: [
          { path: paths.activate, ...page(() => import('@/pages/ActivatePage'), 'Confirm your email') },
          // Signs in, then moves on by itself (GuestOnly would race it).
          { path: paths.ssoCallback, ...page(() => import('@/pages/SsoCallbackPage'), 'Signing in with Google') },
        ],
      },
      {
        element: <AppLayout />,
        children: [
          {
            errorElement: <RouteErrorPage />,
            children: [
              { index: true, ...page(() => import('@/pages/TodayPage'), 'Today') },
              { path: paths.bookings, ...page(() => import('@/pages/BookingsPage'), 'Bookings') },
              { path: routePatterns.booking, ...page(() => import('@/pages/BookingsPage'), 'Booking') },
              { path: paths.rooms, ...page(() => import('@/pages/RoomsPage'), 'Rooms') },
              { path: paths.archivedRooms, ...page(() => import('@/pages/ArchivedRoomsPage'), 'Archived rooms') },
              { path: routePatterns.room, ...page(() => import('@/pages/RoomDetailsPage'), 'Room details') },
              { path: paths.discounts, ...page(() => import('@/pages/DiscountsPage'), 'Discounts') },
              { path: paths.search, ...page(() => import('@/pages/SearchPage'), 'Search') },
              { path: paths.ratings, ...page(() => import('@/pages/RatingsPage'), 'Ratings') },
              { path: paths.profile, ...page(() => import('@/pages/ProfilePage'), 'Your business') },
              { path: paths.pmsReturn, ...page(() => import('@/pages/PmsReturnPage'), 'PMS plan') },
              { path: '*', element: <NotFoundPage />, handle: { title: 'Page not found' } satisfies RouteHandle },
            ],
          },
        ],
      },
    ],
  },
]
