import { CarFront } from 'lucide-react'
import { Link, Outlet } from 'react-router'

export function AppLayout() {
  return (
    <>
      <header className="border-b border-border bg-white">
        <div className="mx-auto flex max-w-6xl items-center px-5 py-4">
          <Link to="/" className="inline-flex items-center gap-2 rounded text-lg font-bold focus-visible:outline-2 focus-visible:outline-offset-4">
            <CarFront size={22} aria-hidden="true" /> DriveHub
          </Link>
        </div>
      </header>
      <main className="mx-auto grid max-w-6xl gap-5 px-5 py-8 sm:py-12"><Outlet /></main>
    </>
  )
}
