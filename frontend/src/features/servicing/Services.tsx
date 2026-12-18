import {CustomForm} from './Requests'
import { DemoNotice,useCheckout } from '@/features/payment/Status'
import { Reviews } from '@/features/community/Community'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Clock3, MapPin, Wrench } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { ErrorText, Pagination } from '@/components/QueryFeedback'
import { ApiError, request } from '@/features/auth/api'
import { useAuth } from '@/features/auth/context'
import { field, money, panel, type Page } from '@/features/catalog/model'

type Item = {id:string; vendor:string; city:string; name:string; category:string; description:string; location:string; durationMinutes:number; priceMinor:number; active:boolean}
type Slot = {id:string; label:string; location:string; startsAt:string; endsAt:string; priceMinor:number; offered:boolean; reserved:boolean}
const categories = ['GENERAL','OIL_CHANGE','CAR_WASH','TYRES','BATTERY','INSPECTION','OTHER']
const heading = 'text-3xl font-semibold tracking-tight text-slate-950'
const link = 'font-semibold text-blue-700 hover:underline'
const action = 'w-fit rounded-lg bg-blue-700 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-800'
function Categories(){
  return categories.map(c=><option key={c} value={c}>{c.replaceAll('_',' ')}</option>)
}
function Summary({item}:{item:Item}){
  return <div className="grid gap-2 break-words">
    <p className="flex items-center gap-2 w-fit rounded-lg bg-blue-50 px-3 py-2 text-xs font-bold tracking-wider text-blue-800"><Wrench size={16}/> {item.category.replaceAll('_',' ')}</p>
    <h2 className="text-xl font-semibold">{item.name}</h2>
    <p>{item.vendor} · {item.city}</p><p className="text-slate-600">{item.description}</p>
    <p className="flex items-center gap-2 text-sm"><MapPin size={16}/>{item.location}</p>
    <p className="flex items-center gap-2"><Clock3 size={16}/>{item.durationMinutes} min · <strong className="text-lg text-blue-800">{money(item.priceMinor/100)}</strong></p>
  </div>
}
export function Services({area='public'}:{area?:'public'|'vendor'|'admin'}){
  const {user,token}=useAuth()
  const [category,setCategory]=useState(new URLSearchParams(location.search).get('category')==='OTHER'?'OTHER':'')
  const [city,setCity]=useState('')
  const [page,setPage]=useState(0)
  const prefix=area==='public'?'':'/'+area
  const query=new URLSearchParams({page:String(page),size:'12',city,...(category?{category}:{})})
  const list=useQuery({queryKey:['services',area,user?.id,query.toString()],queryFn:()=>request<Page<Item>>(prefix+'/services?'+query,'GET',undefined,token)})
  return <section className="grid gap-5">
    <div className="flex flex-wrap items-center justify-between gap-4">
      <h1 className={heading}>{{public:'Explore Services',vendor:'My Services',admin:'Service catalog'}[area]}</h1>
      {area==='vendor' && <Link className={action} to="/vendor/services/new">Add service</Link>}
      {area!=='public' && <Link className={link} to={prefix+'/bookings?kind=SERVICE'}>Service bookings</Link>}
    </div>
    <div className="grid gap-4 rounded-2xl bg-slate-950 p-5 text-white sm:grid-cols-2">
      <label>City<input className={field} maxLength={100} placeholder="All cities" value={city} onChange={e=>{setCity(e.target.value);setPage(0)}}/></label>
      <label>Category<select className={field} value={category} onChange={e=>{setCategory(e.target.value);setPage(0)}}><option value="">All categories</option><Categories/></select></label>
    </div>
    {area==='public'&&category==='OTHER'&&<CustomForm/>}
    {list.isPending && <p role="status">Loading services…</p>}
    {list.error && <ErrorText error={list.error}/>}
    {list.data && <>
      {!list.data.items.length && !(category==='OTHER'&&area==='public') && <p className={panel}>No services match this view.</p>}
      <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">{list.data.items.map(item=>
        <article key={item.id} className={panel+' flex min-w-0 flex-col justify-between gap-5'}>
          <Summary item={item}/>
          {area!=='public' && <strong>{item.active?'Active':'Inactive'}</strong>}
          {area==='public' && <Link className={action} to={'/services/'+item.id}>View appointments</Link>}
          {area==='vendor' && <div className="flex items-center gap-5"><Link className={action} to={'/vendor/services/'+item.id}>Schedule</Link>
            <Link className={link} to={'/vendor/services/'+item.id+'/edit'}>Edit service</Link></div>}
        </article>)}</div>
      <Pagination page={page} size={12} total={list.data.totalElements} go={setPage}/>
    </>}
  </section>
}

function useItem(vendor:boolean){
  const {id}=useParams()
  const {user,token}=useAuth()
  return useQuery({queryKey:['services','item',vendor,user?.id,id],enabled:!!id,
    queryFn:()=>request<Item>((vendor?'/vendor':'')+'/services/'+id,'GET',undefined,token)})
}
export function EditService(){
  const {id}=useParams()
  const item=useItem(true)
  const {token}=useAuth()
  const cache=useQueryClient()
  const navigate=useNavigate()
  const save=useMutation({mutationFn:(form:FormData)=>request<Item>('/vendor/services'+(id?'/'+id:''),id?'PUT':'POST',{
    ...Object.fromEntries(form),active:form.has('active'),durationMinutes:Number(form.get('durationMinutes')),
    priceMinor:Math.round(Number(form.get('price'))*100),price:undefined
  },token),onSuccess:async data=>{
    await cache.invalidateQueries({queryKey:['services']})
    navigate('/vendor/services/'+data.id)
  }})
  if(item.error)return <ErrorText error={item.error}/>
  if(id && !item.data)return <p role="status">Loading service…</p>
  const s=item.data
  return <form className={panel+' mx-auto grid w-full max-w-2xl gap-4'} onSubmit={e=>{e.preventDefault();save.mutate(new FormData(e.currentTarget))}}>
    <h1 className={heading}>{id?'Edit service':'Add service'}</h1>
    <label>Service name<input className={field} name="name" required maxLength={150} defaultValue={s?.name}/></label>
    <label>Category<select className={field} name="category" defaultValue={s?.category}><Categories/></select></label>
    <label>Description<textarea className={field} name="description" required maxLength={1500} defaultValue={s?.description}/></label>
    <label>Location<input className={field} name="location" required maxLength={200} defaultValue={s?.location}/></label>
    <div className="grid gap-4 sm:grid-cols-2">
      <label>Duration (minutes)<input className={field} name="durationMinutes" type="number" required min={5} max={480} defaultValue={s?.durationMinutes??30}/></label>
      <label>Price (₹)<input className={field} name="price" type="number" required min={1} max={1000000} step="0.01" defaultValue={s?s.priceMinor/100:''}/></label>
    </div>
    <label><input type="checkbox" name="active" defaultChecked={s?.active??true}/> Active in catalog</label>
    <p className="text-sm text-slate-600">Published slots keep their original terms. Deactivation hides availability and preserves reservations.</p>
    {save.error && <ErrorText error={save.error}/>}
    <Button type="submit" className={action} disabled={save.isPending}>Save service</Button>
  </form>
}

const formatter=new Intl.DateTimeFormat('en-IN',{dateStyle:'medium',timeStyle:'short',timeZone:'Asia/Kolkata'})
export function Schedule({vendor=false}:{vendor?:boolean}){
  const {id}=useParams()
  const {user,token}=useAuth()
  const checkout=useCheckout()
  const item=useItem(vendor)
  const navigate=useNavigate()
  const cache=useQueryClient()
  const [date,setDate]=useState('')
  const [page,setPage]=useState(0)
  const [selected,select]=useState('')
  const path=vendor?'/vendor/service-slots':'/service-slots'
  const slots=useQuery({queryKey:['slots',user?.id,path,id,page,date],
    queryFn:()=>request<Page<Slot>>(path+'?serviceId='+id+'&page='+page+(date?'&date='+date:''),'GET',undefined,token)})
  const choice=slots.data?.items.find(s=>s.id===selected)
  const refresh=()=>cache.invalidateQueries({queryKey:['slots']})
  const change=useMutation({mutationFn:({start,block}:{start?:string;block?:string})=>block?
    request(path+'/'+block+'/block','PUT',undefined,token):
    request(path,'POST',{serviceId:id,startsAt:new Date(start+':00+05:30').toISOString()},token),
    onSuccess:(_,input)=>{if(input.start){setDate(input.start.slice(0,10));setPage(0)}},onSettled:refresh})
  const reserve=useMutation({mutationFn:async(slotId:string)=>{
    const storage=['drivehub-slot',user?.id,slotId].join('/')
    const key=sessionStorage.getItem(storage)??crypto.randomUUID()
    sessionStorage.setItem(storage,key)
    try {
      const booking=await request<{id:string}>('/me/bookings/services','POST',{slotId},token,{'Idempotency-Key':key})
      sessionStorage.removeItem(storage)
      return booking
    } catch(error){
      if(error instanceof ApiError && error.status===409)sessionStorage.removeItem(storage)
      throw error
    }
  },onSuccess:b=>{navigate('/me/bookings/'+b.id);void cache.invalidateQueries({queryKey:['bookings']})},onSettled:refresh})
  if(item.error)return <ErrorText error={item.error}/>
  if(!item.data)return <p role="status">Loading service…</p>
  return <section className="grid items-start gap-5 lg:grid-cols-[1fr_2fr]">
    <aside className={panel+' grid min-w-0 gap-5'}><Summary item={item.data}/>
      {vendor && <><Link className={link} to={'/vendor/services/'+id+'/edit'}>Edit service</Link>
        {item.data.active?<form className="grid gap-3" onSubmit={e=>{e.preventDefault();change.mutate({start:String(new FormData(e.currentTarget).get('start'))})}}>
          <label>Start time (IST)<input name="start" type="datetime-local" className={field} required/></label>
          <Button type="submit" disabled={change.isPending} className={action}>Publish slot</Button>
        </form>:<p>Inactive service</p>}</>}
    </aside>
    <div className="grid min-w-0 gap-4">
      <h1 className={heading}>{vendor?'Appointment schedule':'Choose an appointment'}</h1>
      <p>All times are in India Standard Time. Allow at least 15 minutes for checkout.</p>
      <label>Filter by date<input type="date" className={field} value={date} onChange={e=>{setDate(e.target.value);setPage(0);select('')}}/></label>
      {(slots.error||change.error||reserve.error) && <ErrorText error={(slots.error||change.error||reserve.error)!}/>}
      {slots.isPending && <p role="status">Loading slots…</p>}
      {slots.data && <>
        {!slots.data.items.length && <p className={panel}>No appointments available for this selection.</p>}
        {slots.data.items.map(slot=><article key={slot.id} className={panel+' flex flex-wrap items-center justify-between gap-3'}>
          <div className="min-w-0 break-words"><strong>{formatter.formatRange(new Date(slot.startsAt),new Date(slot.endsAt))}</strong>
            <p>{slot.label} · {money(slot.priceMinor/100)} · {slot.location}</p></div>
          {vendor?slot.reserved?<strong>Reserved</strong>:!slot.offered?'Blocked':
            <Button variant="outline" disabled={change.isPending} onClick={()=>change.mutate({block:slot.id})}>Block slot</Button>:
            <Button variant={selected===slot.id?'primary':'outline'} aria-pressed={selected===slot.id} onClick={()=>{reserve.reset();select(slot.id)}}>Select time</Button>}
        </article>)}
        <Pagination page={page} size={slots.data.size} total={slots.data.totalElements} go={setPage}/>
      </>}
      {choice && <aside className="sticky bottom-3 grid gap-3 rounded-2xl border border-blue-200 bg-blue-50 p-5 shadow-sm">
        <h2 className="text-lg font-semibold">Appointment summary</h2>
        <p className="break-words">{choice.label} · {choice.location} · {formatter.formatRange(new Date(choice.startsAt),new Date(choice.endsAt))} IST</p>
        <strong>Total {money(choice.priceMinor/100)}</strong>
        <DemoNotice/>
        {user?.roles.includes('CUSTOMER')?<Button className={action} disabled={!checkout.data?.available||!!checkout.error||reserve.isPending} onClick={()=>reserve.mutate(choice.id)}>Reserve appointment</Button>:
          !user?<Link className={link} to="/login">Sign in to reserve</Link>:<p>Use a customer account to reserve.</p>}
      </aside>}
    </div>
    {!vendor && <div className="lg:col-span-2"><Reviews scope={'services/'+id}/></div>}
  </section>
}
