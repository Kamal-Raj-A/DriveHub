import { ErrorText, Pagination } from '@/components/QueryFeedback'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { request } from '@/features/auth/api'
import { useAuth } from '@/features/auth/context'
import { Button } from '@/components/ui/button'
import { Dates, Image, Loading, Select } from './CatalogPages'
import { field, panel, link, range, money, types, fuels, transmissions, type Listing, type Page, type Day } from './model'

export function Listings({admin=false}: {admin?:boolean}) {
  const {token}=useAuth()
  const cache=useQueryClient()
  const [status,setStatus]=useState(admin?'PENDING':'')
  const [active,setActive]=useState('')
  const [page,setPage]=useState(0)
  const path=admin?'/admin/cars':'/vendor/cars'
  const list=useQuery({queryKey:['listings',path,status,active,page],queryFn:()=>request<Page<Listing>>(
    path+'?'+new URLSearchParams({page:String(page),...(status&&{status}),...(active&&{active})}), 'GET',undefined,token)})
  const action=useMutation({
    mutationFn: ({id,decision,reason}:{id:string;decision?:string;reason?:string})=>decision==='REACTIVATE'
      ? request(path+'/'+id+'/reactivation','PUT',undefined,token)
      : decision ? request(path+'/'+id+'/decision','PUT',{decision,reason},token)
      : request(path+'/'+id,'DELETE',undefined,token),
    onSuccess: async()=>{await Promise.all(['listings','cars','car','catalog-options','availability'].map(key=>cache.invalidateQueries({queryKey:[key]})))},
  })
  return <section className="grid gap-5"><header className="flex flex-wrap items-center justify-between gap-3 rounded-2xl bg-slate-950 p-7 text-white">
    <h1 className="text-3xl font-semibold">{admin?'Listing management':'My Fleet'}</h1>
    {!admin&&<Link className={link} to="/vendor/fleet/new">Add car</Link>}
  </header>
    {admin&&<div className={panel+' flex flex-wrap gap-4'}>
      <label>Approval status<select aria-label="Approval status" className={field} value={status} onChange={e=>{setStatus(e.target.value);setPage(0)}}>
        <option value="">All statuses</option><option>PENDING</option><option>APPROVED</option><option>REJECTED</option></select></label>
      <label>Publication<select aria-label="Publication" className={field} value={active} onChange={e=>{setActive(e.target.value);setPage(0)}}>
        <option value="">All listings</option><option value="true">Active</option><option value="false">Inactive</option></select></label>
    </div>}
    {list.isPending&&<Loading/>}{list.error&&<ErrorText error={list.error}/>}
    {action.error&&<ErrorText error={action.error}/>}
    {list.data&&<>
      {!list.data.items.length&&<p className={panel}>No listings to show.</p>}
      {list.data.items.map(item=><article key={item.car.id} className={panel+' grid gap-4 md:grid-cols-[180px_1fr]'}>
        <div className="overflow-hidden rounded-lg"><Image car={item.car}/></div>
        <div><h2 className="text-xl font-semibold">{item.car.make} {item.car.model}</h2>
          <p className="mt-1 text-sm text-slate-600">{item.car.vendor} · {item.registration} · {item.car.city} · {money(item.car.dailyPrice)} / day</p>
          <p className="mt-2 font-medium text-blue-800">{item.approvalStatus} · {item.active?'Active':'Inactive'}</p>
          {!item.active&&<p className="my-2 text-sm text-slate-600">Off the marketplace. The owner must request reactivation before an administrator can approve it.</p>}
          {!admin&&!item.active&&<Button disabled={action.isPending} onClick={()=>action.mutate({id:item.car.id,decision:'REACTIVATE'})}>Request reactivation</Button>}
          {item.active&&item.approvalStatus==='PENDING'&&<p>Awaiting administrator approval. Hidden from customers.</p>}
          {item.decisionReason&&<p>{item.decisionReason}</p>}
          <div className="mt-3 flex flex-wrap items-center gap-3">
            {!admin&&<><Link className={link} to={'/vendor/fleet/'+item.car.id}>Edit car</Link>
              <Link className="text-blue-800 underline" to={'/vendor/fleet/'+item.car.id+'/availability'}>Availability</Link></>}
            {item.active&&<Button variant="outline" disabled={action.isPending} onClick={()=>action.mutate({id:item.car.id})}>Deactivate</Button>}
            {admin&&item.active&&item.approvalStatus==='PENDING'&&<>
              <Button className="bg-blue-700" disabled={action.isPending} onClick={()=>action.mutate({id:item.car.id,decision:'APPROVED'})}>Approve</Button>
              <form className="flex flex-wrap gap-2" onSubmit={event=>{event.preventDefault();action.mutate({id:item.car.id,decision:'REJECTED',reason:String(new FormData(event.currentTarget).get('reason')).trim()})}}>
                <input className={field+' max-w-56'} name="reason" aria-label="Rejection reason" placeholder="Rejection reason" maxLength={500} required/>
                <Button type="submit" variant="outline" disabled={action.isPending}>Reject</Button>
              </form>
            </>}
          </div>
        </div>
      </article>)}
      <Pagination page={page} size={list.data.size} total={list.data.totalElements} go={setPage}/>
    </>}
  </section>
}

export function EditCar() {
  const {id}=useParams()
  const {token}=useAuth()
  const cache=useQueryClient()
  const navigate=useNavigate()
  const path='/vendor/cars'+(id?'/'+id:'')
  const query=useQuery({queryKey:['listings',path],queryFn:()=>request<Listing>(path,'GET',undefined,token),enabled:!!id})
  const save=useMutation({
    mutationFn:(body:object)=>request<Listing>(path,id?'PUT':'POST',body,token),
    onSuccess:async()=>{await Promise.all(['listings','cars','car','catalog-options'].map(key=>cache.invalidateQueries({queryKey:[key]})));navigate('/vendor/fleet')},
  })
  function submit(event:FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data=Object.fromEntries(new FormData(event.currentTarget))
    save.mutate({...data,year:Number(data.year),seats:Number(data.seats),dailyPrice:Number(data.dailyPrice),
      imageUrls:String(data.imageUrls).split('\n').map(url=>url.trim()).filter(Boolean)})
  }
  if(id&&query.isPending)return <Loading/>
  if(query.error)return <ErrorText error={query.error}/>
  const car=query.data?.car
  const textFields = [
    {key:'make',label:'Brand',value:car?.make,max:80},{key:'model',label:'Model',value:car?.model,max:80},
    {key:'registration',label:'Registration number',value:query.data?.registration,max:32},
    {key:'city',label:'City',value:car?.city,max:100},{key:'pickupLocation',label:'Pickup location',value:car?.pickupLocation,max:220},
  ]
  return <section className={panel}><Link to="/vendor/fleet" className="text-blue-800">Back to fleet</Link>
    <h1 className="my-5 text-3xl font-semibold">{id?'Edit car':'Add car'}</h1>
    {save.error&&<ErrorText error={save.error}/>}
    <form onSubmit={submit} className="grid gap-4 sm:grid-cols-2">
      {textFields.map(f=><label key={f.key} className="grid gap-1 text-sm">{f.label}<input className={field} name={f.key} defaultValue={f.value||''} maxLength={f.max} required/></label>)}
      <label className="grid gap-1 text-sm">Year<input className={field} type="number" name="year" defaultValue={car?.year||''} min="1886" max={new Date().getFullYear()+1} required/></label>
      <Select name="vehicleType" label="Vehicle type" values={types} initial={car?.vehicleType||''} required/>
      <Select name="fuel" label="Fuel" values={fuels} initial={car?.fuel||''} required/>
      <Select name="transmission" label="Transmission" values={transmissions} initial={car?.transmission} required/>
      <label className="grid gap-1 text-sm">Seats<input className={field} type="number" name="seats" min="1" max="20" defaultValue={car?.seats||''} required/></label>
      <label className="grid gap-1 text-sm">Daily price (₹)<input className={field} type="number" name="dailyPrice" min="1" max="999999999.99" step="0.01" defaultValue={car?.dailyPrice||''} required/></label>
      <label className="grid gap-1 text-sm sm:col-span-2">Description<textarea className={field} name="description" maxLength={2000} defaultValue={car?.description||''} required/></label>
      <label className="grid gap-1 text-sm sm:col-span-2">Image URLs (HTTPS, one per line)<textarea className={field} name="imageUrls" defaultValue={car?.imageUrls.join('\n')}/></label>
      <Button className="w-fit bg-blue-700" type="submit" disabled={save.isPending}>{save.isPending?'Saving…':'Save listing'}</Button>
    </form>
  </section>
}

export function FleetCalendar() {
  const {id}=useParams()
  const {token}=useAuth()
  const cache=useQueryClient()
  const [dates,setDates]=useState('')
  const [notice,setNotice]=useState('')
  const path='/vendor/cars/'+id
  const calendar=useQuery({queryKey:['calendar',id,dates],enabled:!!dates,queryFn:()=>request<Day[]>(path+'/calendar?'+dates,'GET',undefined,token)})
  const change=useMutation({
    mutationFn:({data,unblock}:{data:FormData;unblock:boolean})=>unblock
      ? request(path+'/blocks?'+range(data),'DELETE',undefined,token)
      : request(path+'/blocks','POST',{...Object.fromEntries(new URLSearchParams(range(data))),reason:data.get('reason')},token),
    onSuccess:async()=>{setNotice('Availability updated.');await Promise.all(['calendar','cars','availability'].map(key=>cache.invalidateQueries({queryKey:[key]})))},
  })
  function submit(event:FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data=new FormData(event.currentTarget)
    const command=(event.nativeEvent as SubmitEvent).submitter?.getAttribute('value')
    setNotice('')
    change.reset()
    setDates(range(data))
    if(command==='unblock'||command==='block') change.mutate({data,unblock:command==='unblock'})
  }
  return <section className={panel+' grid gap-5'}><Link to="/vendor/fleet" className="text-blue-800">Back to fleet</Link><h1 className="text-3xl font-semibold">Manage availability</h1>
    <form className="grid gap-3" onSubmit={submit}><div className="grid gap-3 sm:grid-cols-2"><Dates/></div>
      <label>Block reason<input className={field} name="reason" maxLength={500}/></label>
      <div className="flex flex-wrap gap-3"><Button type="submit" value="view" variant="outline">View calendar</Button>
        <Button className="bg-blue-700" type="submit" value="block" disabled={change.isPending}>Block dates</Button>
        <Button type="submit" value="unblock" variant="outline" disabled={change.isPending}>Unblock dates</Button></div>
    </form>
    {notice&&<p role="status">{notice}</p>}
    {change.error&&<ErrorText error={change.error}/>}
    {dates&&calendar.isPending&&<Loading/>}
    {calendar.error&&<ErrorText error={calendar.error}/>}
    {calendar.data&&<ul className="grid grid-cols-2 gap-2 sm:grid-cols-4">{calendar.data.map(day=><li key={day.date} className="rounded-lg bg-slate-100 p-2">{day.date}<br/>{day.status}</li>)}</ul>}
  </section>
}
