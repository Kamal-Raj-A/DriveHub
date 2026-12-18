import {Receipt,CancelPaid} from '../payment/Aftercare'
import { DemoNotice,useCheckout } from '@/features/payment/Status'
import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query'
import { ReviewForm } from '@/features/community/Community'
import { PayNow } from '@/features/payment/Payments'
import { Button } from '@/components/ui/button'
import { ApiError, request } from '@/features/auth/api'
import { useAuth } from '@/features/auth/context'
import { ErrorText, Pagination } from '@/components/QueryFeedback'
import { field, money, panel, type Page, type Preview } from '@/features/catalog/model'

const states = ['PENDING','CONFIRMED','CANCELLED','EXPIRED','COMPLETED']
type Area = 'me' | 'vendor' | 'admin'
type Booking = {
  kind:'RENTAL'|'SERVICE'; service:string|null; startsAt:string; endsAt:string
  id: string; carId: string; vehicle: string; pickup: string; status: string; startDate: string; endDate: string
  unitPriceMinor: number; quantity: number; paymentStatus:string; totalMinor: number; expiresAt: string; canCancel: boolean; canComplete:boolean
}
const heading = 'text-3xl font-semibold tracking-tight text-slate-950'
const path = (area: Area) => '/' + area + '/bookings'
const title = { me: 'My Bookings', vendor: 'Vendor bookings', admin: 'Platform bookings' }
async function refreshInventory(cache: QueryClient) {
  await Promise.all(['bookings','cars','availability','calendar','slots'].map(key => cache.invalidateQueries({queryKey:[key]})))
}

export function Reserve({id, dates, preview}: {id:string; dates:string; preview: Preview}) {
  const {user,token} = useAuth()
  const navigate = useNavigate()
  const cache = useQueryClient()
  const checkout=useCheckout()
  const range = new URLSearchParams(dates)
  const startDate = range.get('startDate')!
  const endDate = range.get('endDate')!
  const storageKey = ['drivehub-rental', user?.id, id, dates].join('/')
  const reserve = useMutation({
    mutationFn: async () => {
      const key = sessionStorage.getItem(storageKey) ?? crypto.randomUUID()
      sessionStorage.setItem(storageKey,key)
      return request<Booking>('/me/bookings/rentals','POST',{carId:id,startDate,endDate},token,{'Idempotency-Key':key})
    },
    onSuccess: async booking => {
      sessionStorage.removeItem(storageKey)
      navigate('/me/bookings/'+booking.id)
      await refreshInventory(cache)
    },
    onError: async error => {
      if (error instanceof ApiError && error.status === 409) {
        sessionStorage.removeItem(storageKey)
        await refreshInventory(cache)
      }
    }
  })
  return <section className="grid gap-3">
    {preview.available && <>
      <p>{startDate} to {endDate} · {preview.quantity} day(s) × {money((preview.unitPriceMinor??0)/100)} per day</p>
      <DemoNotice/>
      {user?.roles.includes('CUSTOMER') ? <Button type="button" className="w-fit bg-blue-700" disabled={!checkout.data?.available||!!checkout.error||reserve.isPending}
        onClick={()=>reserve.mutate()}>{reserve.isPending ? 'Reserving…' : 'Reserve car'}</Button>
        : !user && <Link className="text-blue-800 underline" to="/login">Sign in to reserve</Link>}
    </>}
    {reserve.error && <ErrorText error={reserve.error}/>}
  </section>
}

function schedule(b:Booking) {
  return b.kind==='SERVICE'?new Intl.DateTimeFormat('en-IN',{dateStyle:'medium',timeStyle:'short',timeZone:'Asia/Kolkata'})
    .formatRange(new Date(b.startsAt),new Date(b.endsAt))+' IST':b.startDate+' to '+b.endDate+' · Return date excluded'
}

export function BookingList({area}: {area:Area}) {
  const {user,token}=useAuth()
  const [params,setParams]=useSearchParams()
  const query=params.toString()
  const bookings=useQuery({queryKey:['bookings',user?.id,area,query],
    queryFn:()=>request<Page<Booking>>(path(area)+'?'+query,'GET',undefined,token)})
  function filter(name:string,value:string) {
    const next=new URLSearchParams(params)
    if (value) next.set(name,value)
    else next.delete(name)
    if(name!=='page') next.delete('page')
    setParams(next)
  }
  return <section className="grid gap-5">
    <h1 className={heading}>{title[area]}</h1>
    <div className={panel+' grid gap-4 sm:grid-cols-3'}>
      <label>Booking type<select className={field} value={params.get('kind')||''} onChange={e=>filter('kind',e.target.value)}>
        <option value="">All bookings</option><option value="RENTAL">Rentals</option><option value="SERVICE">Services</option></select></label>
      <label>Status<select aria-label="Status" className={field} value={params.get('status')||''} onChange={e=>filter('status',e.target.value)}>
        <option value="">All statuses</option>{states.map(state=><option key={state}>{state}</option>)}</select></label>
      <label className="flex items-center gap-2"><input type="checkbox" checked={params.get('upcoming')==='true'}
        onChange={e=>filter('upcoming',e.target.checked?'true':'')}/>Upcoming only</label>
      {area==='admin' && [['from','Starts from'],['to','Starts before']].map(([key,label])=><label key={key}>{label}
        <input className={field} type="date" value={params.get(key)||''} onChange={e=>filter(key,e.target.value)}/></label>)}
    </div>
    {bookings.isPending && <p role="status">Loading bookings…</p>}
    {bookings.error && <ErrorText error={bookings.error}/>}
    {bookings.data && <>
      {bookings.data.items.length===0 && <p className={panel}>No bookings match this view.</p>}
      {bookings.data.items.map(item=><Link key={item.id} to={path(area)+'/'+item.id}
        className={panel+' flex flex-wrap items-center justify-between gap-4 hover:border-blue-600'}>
        <div><h2 className="text-xl font-semibold">{item.service??item.vehicle}</h2><p>{item.kind} · {schedule(item)}</p></div>
        <div><p className="status" data-state={item.status}>{item.status}</p><p>{money(item.totalMinor/100)}</p></div>
      </Link>)}
      <Pagination page={bookings.data.page} size={bookings.data.size} total={bookings.data.totalElements} go={p=>filter('page',String(p))}/>
    </>}
  </section>
}

function Countdown({deadline}: {deadline:string}) {
  const [now,setNow]=useState(Date.now)
  useEffect(()=>{const interval=window.setInterval(()=>setNow(Date.now()),1000);return ()=>window.clearInterval(interval)},[])
  const seconds=Math.max(0,Math.ceil((Date.parse(deadline)-now)/1000))
  return <p>Payment window remaining <strong className="ml-2 text-xl tabular-nums text-blue-900">{Math.floor(seconds/60)}:{String(seconds%60).padStart(2,'0')}</strong></p>
}

export function BookingDetails({area}: {area:Area}) {
  const {id}=useParams()
  const {user,token}=useAuth()
  const cache=useQueryClient()
  const url=path(area)+'/'+id
  const key=['bookings',user?.id,area,'detail',id]
  const detail=useQuery({queryKey:key,queryFn:()=>request<Booking>(url,'GET',undefined,token),
    refetchInterval:query=>query.state.data?.status==='PENDING' ? 5000 : area==='vendor' && query.state.data?.kind==='SERVICE' && query.state.data.status==='CONFIRMED' ? 30000 : false})
  const cancel=useMutation({mutationFn:()=>request<Booking>(url+'/cancellation','PUT',undefined,token),
    onSuccess:data=>cache.setQueryData(key,data),onSettled:()=>refreshInventory(cache)})
  const complete=useMutation({mutationFn:()=>request<Booking>(url+'/completion','PUT',undefined,token),
    onSuccess:data=>cache.setQueryData(key,data),onSettled:()=>refreshInventory(cache)})
  const b=detail.data
  return <article className="grid gap-4">
    <Link to={path(area)} className="text-blue-800 underline">{title[area]}</Link>
    {detail.isPending && <p role="status">Loading reservation…</p>}
    {detail.error && <ErrorText error={detail.error}/>}
    {b && <section className={panel+' grid gap-4'}>
      <p className="status" data-state={b.status}>{b.kind} · Reservation #{b.id} · {b.status}</p>
      <h1 className={heading}>{b.service??b.vehicle}</h1><p>{b.kind==='SERVICE'?'Location':'Pickup at'} {b.pickup}</p>
      <p>{schedule(b)}</p>
      <div className="border-y border-slate-200 py-4">{b.kind==='RENTAL' && <p>{b.quantity} day(s) × {money(b.unitPriceMinor/100)}</p>}
        <p className="text-xl font-semibold">Total {money(b.totalMinor/100)}</p></div>
      {b.status==='PENDING' && <div className="rounded-xl bg-blue-50 p-4"><Countdown deadline={b.expiresAt}/>
        <p>Unpaid holds expire automatically.</p>{area==='me' && <PayNow booking={b.id}/>}</div>}
      {b.status==='CONFIRMED'&&<p className="rounded-xl bg-emerald-50 p-4 font-semibold text-emerald-900">Payment verified. Your reservation is confirmed.</p>}
      {b.paymentStatus==='UNDER_REVIEW'&&<p className="rounded-xl bg-amber-50 p-4">A payment or refund is under review. Check notifications for updates.</p>}
      <p>Test Mode · Payment status · {b.paymentStatus.replaceAll('_',' ')}</p>
      {area==='me'&&b.paymentStatus==='CAPTURED'&&<Receipt id={b.id}/>}
      {area==='me'&&b.status==='CONFIRMED'&&b.canCancel&&<CancelPaid id={b.id} total={b.totalMinor}/>}
      {area==='me' && b.status==='PENDING' && b.canCancel && <Button className="w-fit" variant="outline" disabled={cancel.isPending} onClick={()=>cancel.mutate()}>
        {cancel.isPending?'Cancelling…':'Cancel unpaid booking'}</Button>}
      {area==='vendor' && b.kind==='SERVICE' && b.status==='CONFIRMED' && <>
        <p>Completion is available after the appointment ends.</p>
        <Button className="w-fit" disabled={!b.canComplete || complete.isPending} onClick={()=>complete.mutate()}>Complete appointment</Button>
        {complete.error && <ErrorText error={complete.error}/>}</>}
      {area==='me'&&b.status==='COMPLETED'&&<details><summary className="cursor-pointer font-semibold text-blue-700">Review this booking</summary><ReviewForm booking={b.id}/></details>}
      {cancel.error && <ErrorText error={cancel.error}/>}
    </section>}
  </article>
}
