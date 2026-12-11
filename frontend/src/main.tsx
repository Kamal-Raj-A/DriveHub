import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { BrowserRouter, Route, Routes } from 'react-router'
import { AppLayout } from '@/app/AppLayout'
import { LandingPage } from '@/features/home/LandingPage'
import { AuthProvider } from '@/features/auth/AuthProvider'
import { AuthPage } from '@/features/auth/AuthPage'
import { Dashboard, Protected, Unauthorized } from '@/features/auth/AccountPages'
import './index.css'

const queryClient = new QueryClient()
const container = document.getElementById('root')
if (!container) throw new Error('Missing application root')

createRoot(container).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <AuthProvider><BrowserRouter>
        <Routes>
          <Route element={<AppLayout />}>
            <Route index element={<LandingPage />} />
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
