import { Requests } from './features/servicing/Requests'
import { Support } from './features/home/Support'
import { Security } from './features/auth/Security'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { BrowserRouter, Route, Routes } from 'react-router'
import { AppLayout } from '@/app/AppLayout'
import { LandingPage } from '@/features/home/LandingPage'
import { AuthProvider } from '@/features/auth/AuthProvider'
import { AuthPage } from '@/features/auth/AuthPage'
import { Dashboard, Protected, Unauthorized } from '@/features/auth/AccountPages'
import { Explore, CarDetails } from '@/features/catalog/CatalogPages'
import { Listings, EditCar, FleetCalendar } from '@/features/catalog/Management'
import { BookingList, BookingDetails } from '@/features/booking/BookingPages'
import { PaymentHistory } from '@/features/payment/Payments'
import { Services, Schedule, EditService } from '@/features/servicing/Services'
import { Inbox,Reviews } from '@/features/community/Community'
import './index.css'

const bookingRoles = { me: 'CUSTOMER', vendor: 'VENDOR', admin: 'ADMIN' } as const
const queryClient = new QueryClient()
const container = document.getElementById('root')
if (!container) throw new Error('Missing application root')

createRoot(container).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <AuthProvider><BrowserRouter>
        <Routes>
          <Route element={<AppLayout />}>
            {(['verify','forgot-password','reset-password'] as const).map(mode=><Route key={mode} path={mode} element={<Security key={mode} mode={mode}/>}/>)}
            <Route element={<Protected/>}><Route path="security" element={<Security mode="security"/>}/></Route>
            <Route path="about" element={<Support/>}/><Route path="contact" element={<Support/>}/>
            <Route index element={<LandingPage />} />
            <Route path="services" element={<Services/>}/>
            <Route path="services/:id" element={<Schedule/>}/>
            <Route element={<Protected role="ADMIN"/>}><Route path="admin/services" element={<Services area="admin"/>}/></Route>
            <Route path="cars" element={<Explore />} />
            <Route path="cars/:id" element={<CarDetails />} />
            <Route element={<Protected role="VENDOR" />}>
              <Route path="vendor/services" element={<Services area="vendor"/>}/>
              <Route path="vendor/services/new" element={<EditService/>}/>
              <Route path="vendor/services/:id/edit" element={<EditService/>}/>
              <Route path="vendor/services/:id" element={<Schedule vendor/>}/>
              <Route path="vendor/fleet" element={<Listings />} />
              <Route path="vendor/fleet/new" element={<EditCar />} />
              <Route path="vendor/fleet/:id" element={<EditCar />} />
              <Route path="vendor/fleet/:id/availability" element={<FleetCalendar />} />
            </Route>
            <Route element={<Protected role="ADMIN" />}><Route path="admin/cars" element={<Listings admin />} /></Route>
            {(['me','vendor','admin'] as const).map(area=><Route key={area} element={<Protected role={bookingRoles[area]} />}>
              <Route path={area+'/requests'} element={<Requests area={area}/>}/>
              <Route path={area+'/bookings'} element={<BookingList area={area}/>}/>
              <Route path={area+'/bookings/:id'} element={<BookingDetails area={area}/>}/>
            </Route>)}
            <Route element={<Protected role="CUSTOMER"/>}><Route path="me/payments" element={<PaymentHistory/>}/></Route>
            <Route element={<Protected role="ADMIN"/>}><Route path="admin/payments" element={<PaymentHistory admin/>}/></Route>
            <Route element={<Protected/>}><Route path="notifications" element={<Inbox/>}/></Route>
            <Route element={<Protected role="CUSTOMER"/>}><Route path="me/reviews" element={<Reviews scope="me"/>}/></Route>
            <Route element={<Protected role="ADMIN"/>}><Route path="admin/reviews" element={<Reviews scope="admin"/>}/></Route>
            <Route path="login" element={<AuthPage key="login" mode="login" />} />
            <Route path="register" element={<AuthPage key="customer" mode="customer" />} />
            <Route path="register/vendor" element={<AuthPage key="vendor" mode="vendor" />} />
            <Route path="unauthorized" element={<Unauthorized />} />
            <Route element={<Protected role="CUSTOMER" />}><Route path="customer" element={<Dashboard title="Customer dashboard" />} /></Route>
            <Route element={<Protected role="VENDOR" />}><Route path="vendor" element={<Dashboard title="Vendor dashboard" />} /></Route>
            <Route element={<Protected role="ADMIN" />}><Route path="admin" element={<Dashboard title="Admin dashboard" />} /></Route>
            <Route element={<Protected pending />}><Route path="vendor/pending" element={<Dashboard title="Vendor approval pending" />} /></Route>
            <Route path="*" element={<h1 className="text-2xl font-semibold">Page not found</h1>} />
          </Route>
        </Routes>
      </BrowserRouter></AuthProvider>
    </QueryClientProvider>
  </StrictMode>,
)
