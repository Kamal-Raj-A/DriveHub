import { Link } from 'react-router'
import { CarFront, Wrench } from 'lucide-react'
import { ApiStatus } from '@/features/status/ApiStatus'

export function LandingPage() {
  return (
    <>
      <section className="rounded-3xl bg-[#132b25] px-6 py-16 text-white sm:px-12 sm:py-24">
        <h1 className="max-w-2xl text-4xl font-semibold tracking-tight sm:text-6xl">Car rentals and service appointments</h1>
        <p className="mt-5 max-w-[50ch] text-base leading-relaxed text-[#c4dacf] sm:text-lg">DriveHub brings independent rental and service vendors together in one place.</p>
      </section>
      <div className="grid gap-4 sm:grid-cols-2">
        <section className="rounded-xl border border-border bg-white p-6">
          <CarFront aria-hidden="true" className="mb-4 text-primary" />
          <h2 className="text-lg font-semibold">Rent a car</h2>
          <p className="mt-2 text-sm text-slate-600">Browse vehicles and check availability for your travel dates.</p>
          <Link className="mt-3 inline-block font-semibold text-blue-800 underline" to="/cars">Explore cars</Link>
        </section>
        <section className="rounded-xl border border-border bg-white p-6">
          <Wrench aria-hidden="true" className="mb-4 text-primary" />
          <h2 className="text-lg font-semibold">Book a service</h2>
          <p className="mt-2 text-sm text-slate-600">Compare prices and reserve a workshop appointment near you.</p>
          <Link className="mt-3 inline-block font-semibold text-blue-800 underline" to="/services">Explore services</Link>
        </section>
      </div>
      {import.meta.env.DEV && <ApiStatus />}
    </>
  )
}
