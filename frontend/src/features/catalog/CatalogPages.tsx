import { Reviews } from '@/features/community/Community'
import { ErrorText, Pagination } from '@/components/QueryFeedback'
import { useState, type FormEvent } from 'react'
import { Link, useParams, useSearchParams } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { CarFront } from 'lucide-react'
import { Reserve } from '@/features/booking/BookingPages'
import { Button } from '@/components/ui/button'
import { request } from '@/features/auth/api'
import { field, panel, money, types, fuels, transmissions, range, type Car, type Page, type Preview } from './model'

export function Loading() {
  return <div role="status" aria-label="Loading listings" className="grid gap-4 sm:grid-cols-3">
    {[0,1,2].map(i=><div key={i} aria-hidden="true" className="h-48 animate-pulse rounded-2xl bg-slate-200" />)}
  </div>
}
export function Image({car}: {car: Car}) {
  const [failedUrl,setFailedUrl]=useState<string>()
  return <div className="relative aspect-[16/9] overflow-hidden bg-gradient-to-br from-slate-950 to-blue-900">
    <CarFront aria-hidden="true" className="absolute inset-0 m-auto h-20 w-20 text-blue-200" />
    {car.imageUrls[0] && car.imageUrls[0]!==failedUrl && <img onError={()=>setFailedUrl(car.imageUrls[0])} referrerPolicy="no-referrer" loading="lazy"
      className="relative h-full w-full object-cover" src={car.imageUrls[0]} alt={car.make+' '+car.model} />}
  </div>
}
export function Select({name,label,values,initial='',required=false}: {name:string;label:string;values:string[];initial?:string;required?:boolean}) {
  return <label className="grid gap-1 text-sm font-medium">{label}
    <select aria-label={label} className={field} name={name} defaultValue={initial} required={required}>
      <option value="">{required ? 'Select' : 'Any'}</option>
      {values.map(value=><option key={value}>{value}</option>)}
    </select>
  </label>
}
export function Dates({start='',end=''}: {start?:string;end?:string}) {
  return <><label className="grid gap-1 text-sm">Pickup date<input className={field} type="date" name="startDate" defaultValue={start} /></label>
    <label className="grid gap-1 text-sm">Return date<input className={field} type="date" name="endDate" defaultValue={end} /></label></>
}
export function Explore() {
  const [params,setParams]=useSearchParams()
  const query=params.toString()
  const cars=useQuery({queryKey:['cars',query],queryFn:()=>request<Page<Car>>('/cars?'+query)})
  const options=useQuery({queryKey:['catalog-options'],queryFn:()=>request<{cities:string[];makes:string[]}>('/cars/filters')})
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const next=new URLSearchParams()
    for (const [key,value] of new FormData(event.currentTarget)) if (typeof value==='string' && value.trim()) {
      next.set(key,key.endsWith('RateMinor') ? String(Math.round(Number(value)*100)) : value.trim())
    }
    setParams(next)
  }
  return <div className="grid gap-6 text-slate-950">
    <header className="rounded-3xl bg-slate-950 p-7 text-white sm:p-12"><h1 className="text-4xl font-semibold">Explore cars</h1>
      <p className="mt-3 text-blue-100">Choose your city and dates to see available vehicles. The return day is excluded.</p></header>
    <form key={query} onSubmit={submit} className={panel+' grid gap-4 sm:grid-cols-2 lg:grid-cols-4'}>
      {[['city','City',options.data?.cities],['make','Brand',options.data?.makes]].map(([key,label,values])=><label key={String(key)} className="grid gap-1 text-sm">{label as string}
        <input className={field} name={String(key)} list={String(key)+'-options'} defaultValue={params.get(String(key))||''}/>
        <datalist id={String(key)+'-options'}>{(values as string[]|undefined)?.map(value=><option key={value} value={value}/>)}</datalist>
      </label>)}
      <Select name="vehicleType" label="Vehicle type" values={types} initial={params.get('vehicleType')||''} />
      <Select name="fuel" label="Fuel" values={fuels} initial={params.get('fuel')||''} />
      <Select name="transmission" label="Transmission" values={transmissions} initial={params.get('transmission')||''} />
      <label className="grid gap-1 text-sm">Seats<input className={field} type="number" name="seats" min="1" max="20" defaultValue={params.get('seats')||''}/></label>
      {['min','max'].map(key=><label key={key} className="grid gap-1 text-sm">{key==='min'?'Minimum':'Maximum'} daily price (₹)
        <input className={field} name={key+'DailyRateMinor'} type="number" min="0" step="0.01" defaultValue={params.has(key+'DailyRateMinor') ? Number(params.get(key+'DailyRateMinor'))/100 : ''}/></label>)}
      <Dates start={params.get('startDate')||''} end={params.get('endDate')||''} />
      <label className="grid gap-1 text-sm">Sort<select aria-label="Sort" className={field} name="sort" defaultValue={params.get('sort')||'RECENT'}>
        <option value="RECENT">Recently added</option><option value="PRICE_ASC">Lowest price</option><option value="PRICE_DESC">Highest price</option>
      </select></label>
      <div className="flex items-end gap-3"><Button type="submit" className="bg-blue-700">Search</Button><Link to="/cars" className="py-2 text-blue-800">Clear</Link></div>
    </form>
    {cars.isPending && <Loading/>}
    {cars.error && <ErrorText error={cars.error}/>}
    {cars.data && (cars.data.items.length ? <>
      <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">{cars.data.items.map(car=><Link key={car.id} to={'/cars/'+car.id+(query?'?'+query:'')}
        className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm transition hover:-translate-y-1 hover:border-blue-600 hover:shadow-lg">
        <Image car={car}/><div className="p-5"><h2 className="text-xl font-semibold">{car.make} {car.model}</h2>
          <p className="mt-2 rounded-lg bg-slate-50 p-2 text-sm text-slate-600">{car.city} · {car.fuel} · {car.transmission} · {car.seats} seats</p>
          <p className="mt-4 text-lg font-bold text-blue-800">{money(car.dailyPrice)} / day</p></div>
      </Link>)}</div>
      <Pagination page={cars.data.page} size={cars.data.size} total={cars.data.totalElements} go={page=>{const next=new URLSearchParams(params);next.set('page',String(page));setParams(next)}}/>
    </> : <p className={panel}>No cars match these filters.</p>)}
  </div>
}
export function CarDetails() {
  const {id}=useParams()
  const [params]=useSearchParams()
  const [dates,setDates]=useState('')
  const {data:car,error,isPending}=useQuery({queryKey:['car',id],queryFn:()=>request<Car>('/cars/'+id)})
  const preview=useQuery({queryKey:['availability',id,dates],enabled:!!dates,queryFn:()=>request<Preview>('/cars/'+id+'/availability?'+dates)})
  if (isPending) return <Loading/>
  if (error) return <ErrorText error={error}/>
  return <article className="grid gap-5">
    <Link to="/cars" className="text-blue-800">Back to cars</Link>
    <div className="overflow-hidden rounded-2xl"><Image car={car}/></div>
    <section className={panel}><h1 className="text-4xl font-semibold">{car.make} {car.model}</h1>
      <p className="mt-2">{[car.year,car.vehicleType,car.fuel,car.transmission,car.seats+' seats'].filter(Boolean).join(' · ')}</p>
      <p className="mt-3">{car.description}</p><p className="mt-3">{car.vendor} · {car.pickupLocation||car.city}</p>
      <p className="mt-4 font-semibold text-blue-800">{money(car.dailyPrice)} / day</p></section>
    <form className={panel+' grid gap-4'} onChange={()=>setDates('')} onSubmit={event=>{event.preventDefault();const next=range(new FormData(event.currentTarget));if(next===dates) void preview.refetch();else setDates(next)}}>
      <h2 className="text-xl font-semibold">Check availability</h2>
      <div className="grid gap-3 sm:grid-cols-2"><Dates start={params.get('startDate')||''} end={params.get('endDate')||''}/></div>
      <Button type="submit" className="w-fit bg-blue-700">Check dates</Button>
      {preview.isFetching && <p role="status">Checking dates…</p>}
      {preview.error && <ErrorText error={preview.error}/>}
      {preview.data && !preview.isFetching && !preview.error && <p role="status">{preview.data.available ? 'Available · Estimated total '+money((preview.data.quoteMinor??0)/100) : 'Unavailable for these dates.'}</p>}
      {preview.data && dates && !preview.isFetching && !preview.error && <Reserve key={id+dates} id={car.id} dates={dates} preview={preview.data}/>}
    </form>
    <Reviews scope={'cars/'+id}/>
  </article>
}
