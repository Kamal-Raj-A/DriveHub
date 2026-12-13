import { CarFront } from 'lucide-react'
import { Link, Outlet } from 'react-router'

import { useAuth } from '@/features/auth/context'
import { home } from '@/features/auth/api'

export function AppLayout() {
  const { user, logout } = useAuth()
  return (
    <>
      <header className="border-b border-border bg-white">
        <div className="mx-auto flex max-w-6xl flex-wrap gap-4 items-center px-5 py-4">
          <Link to="/" className="inline-flex items-center gap-2 rounded text-lg font-bold focus-visible:outline-2 focus-visible:outline-offset-4">
            <CarFront size={22} aria-hidden="true" /> DriveHub
          </Link>
          <nav aria-label="Account" className="ml-auto flex flex-wrap items-center gap-4 text-sm font-semibold text-primary">
            <Link to="/cars">Explore Cars</Link>
            <Link to="/services">Explore Services</Link>
            {user?.roles.includes('VENDOR') && <Link to="/vendor/services">My Services</Link>}
            {user?.roles.includes('ADMIN') && <Link to="/admin/services">Service catalog</Link>}
            {user ? <>
              {user.roles.includes('VENDOR') && <Link to="/vendor/fleet">My Fleet</Link>}
              {user.roles.includes('ADMIN') && <Link to="/admin/cars">Car listings</Link>}
              {user.roles.includes('CUSTOMER') && <Link to="/me/bookings">My Bookings</Link>}
              {user.roles.includes('VENDOR') && <Link to="/vendor/bookings">Vendor bookings</Link>}
              {user.roles.includes('ADMIN') && <Link to="/admin/bookings">Platform bookings</Link>}
              {user.roles.includes('CUSTOMER') && <Link to="/me/payments">Payment history</Link>}
              {user.roles.includes('ADMIN') && <Link to="/admin/payments">Payments and reviews</Link>}
              <Link to={home(user)}>My account</Link>
              {user.roles.includes('CUSTOMER') && <Link to="/customer">Customer</Link>}
              <Link to="/" onClick={logout}>Sign out</Link>
            </> : <><Link to="/login">Sign in</Link><Link to="/register">Register</Link></>}
          </nav>
        </div>
      </header>
      <main className="mx-auto grid max-w-6xl gap-5 px-5 py-8 sm:py-12"><Outlet /></main>
    </>
  )
}
