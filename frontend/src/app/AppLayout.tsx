import { CarFront, LayoutDashboard } from 'lucide-react'
import { Link, NavLink, Outlet, useLocation } from 'react-router'
import { useAuth } from '@/features/auth/context'
import { home } from '@/features/auth/api'
import { NoticeBell } from '@/features/community/Community'
import { ApiStatus } from '@/features/status/ApiStatus'

const admin=[['/admin','Overview'],['/admin/requests','Service requests'],['/admin/cars','Car listings'],['/admin/services','Service catalog'],['/admin/bookings','Platform bookings'],['/admin/payments','Payments and reviews'],['/admin/reviews','Review moderation']]
const vendor=[['/vendor','Overview'],['/vendor/requests','Service requests'],['/vendor/fleet','My Fleet'],['/vendor/services','My Services'],['/vendor/bookings','Vendor bookings']]
export function AppLayout(){
  const {user,logout}=useAuth()
  const path=useLocation().pathname
  const links=path.startsWith('/admin')&&user?.roles.includes('ADMIN')?admin:path.startsWith('/vendor')&&user?.roles.includes('VENDOR')?vendor:null
  return <>
    <header className="border-b border-border bg-white">
      <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-5 py-4">
        <Link to="/" className="flex items-center gap-2 text-xl font-extrabold tracking-tight">
          <span className="rounded-xl bg-blue-700 p-2 text-white"><CarFront size={22}/></span><span>Drive<span className="text-blue-700">Hub</span></span>
        </Link>
        <nav aria-label="Marketplace" className="order-last flex w-full flex-wrap items-center gap-x-5 gap-y-3 text-sm font-semibold md:order-none md:w-auto">
          <NavLink to="/cars">Explore Cars</NavLink><NavLink to="/services">Explore Services</NavLink><NavLink to="/about">About &amp; support</NavLink>
          {user?.roles.includes('CUSTOMER')&&<><NavLink to="/me/bookings">My Bookings</NavLink><NavLink to="/me/requests">My requests</NavLink><NavLink to="/me/payments">Payment history</NavLink></>}
        </nav>
        <nav aria-label="Account" className="flex flex-wrap items-center gap-3 text-sm font-semibold">
          {user?<><NoticeBell/><Link to="/security">Security</Link><Link to={home(user)} className="flex items-center gap-1 text-blue-700"><LayoutDashboard size={16}/>My account</Link>
            {user.roles.includes('CUSTOMER')&&home(user)!=='/customer'&&<Link to="/customer">Customer</Link>}
            <Link to="/" onClick={logout}>Sign out</Link></>:<><Link to="/login">Sign in</Link><Link to="/register" className="rounded-lg bg-blue-700 px-4 py-2 text-white">Register</Link></>}
        </nav>
      </div>
    </header>
    <main className={'mx-auto grid min-h-[72vh] max-w-7xl items-start gap-6 px-4 py-6 sm:px-6 sm:py-9 '+(links?'lg:grid-cols-[210px_minmax(0,1fr)]':'grid-cols-1')}>
      {links&&<nav aria-label="Workspace" className="flex flex-wrap gap-1 rounded-2xl bg-slate-950 p-3 text-sm font-semibold text-white lg:sticky lg:top-5 lg:grid">
        {links.map(([to,name])=><NavLink key={to} end to={to} className={({isActive})=>'rounded-lg px-3 py-3 '+(isActive?'bg-blue-600':'hover:bg-slate-800')}>{name}</NavLink>)}
      </nav>}
      <div className="grid min-w-0 gap-5"><Outlet/></div>
    </main>
    <footer className="mt-12 bg-slate-950 px-6 py-10 text-sm text-slate-300">
      <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-5">
        <strong className="text-xl text-white">DriveHub</strong><Link to="/cars">Car rentals</Link><Link to="/services">Vehicle care</Link><Link to="/about">About us</Link><Link to="/contact#contact">Contact &amp; FAQ</Link>
        {!user&&<Link to="/register/vendor">Become a vendor</Link>}<span>India · INR · Test Mode</span>
      </div>
      {import.meta.env.DEV&&<details className="mx-auto mt-6 max-w-7xl"><summary>System status</summary><ApiStatus/></details>}
    </footer>
  </>
}
