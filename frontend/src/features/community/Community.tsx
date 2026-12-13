import { useState } from 'react'
import { Bell, Star } from 'lucide-react'
import { Link } from 'react-router'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { useAuth } from '@/features/auth/context'
import { request } from '@/features/auth/api'
import { panel,field } from '@/features/catalog/model'
import { ErrorText,Pagination } from '@/components/QueryFeedback'
import { Button } from '@/components/ui/button'

type Notice={id:string;message:string;destination:string;createdAt:string;read:boolean}
function useInbox(page=0){
  const {user,token}=useAuth()
  return useQuery({queryKey:['inbox',user?.id,page],enabled:!!user,refetchInterval:30000,
    queryFn:()=>request<{items:Notice[];unread:number}>('/me/notifications?page='+page,'GET',undefined,token)})
}
export function NoticeBell(){
  const {data}=useInbox()
  return <Link to="/notifications" className="flex items-center gap-1" aria-label={'Notifications · '+(data?.unread??0)+' unread'}>
    <Bell size={19}/>{!!data?.unread && <span className="rounded-full bg-blue-700 px-2 text-xs text-white">{data.unread}</span>}</Link>
}
export function Inbox(){
  const {token}=useAuth()
  const [page,setPage]=useState(0)
  const list=useInbox(page)
  const cache=useQueryClient()
  const mark=useMutation({mutationFn:(id:string)=>request('/me/notifications/'+(id?id+'/':'')+'read','PUT',undefined,token),
    onSuccess:()=>cache.invalidateQueries({queryKey:['inbox']})})
  return <section className="grid gap-4"><div className="flex flex-wrap items-center justify-between gap-3">
    <h1 className="text-3xl font-bold">Notifications</h1>
    <Button disabled={mark.isPending||!list.data?.unread} onClick={()=>mark.mutate('')}>Mark all as read</Button></div>
    {list.isPending && <p>Loading notifications…</p>}
    {list.error && <ErrorText error={list.error}/>}{mark.error && <ErrorText error={mark.error}/>}
    {list.data?.items.length===0 && <p className={panel}>No notifications here yet.</p>}
    {list.data?.items.map(n=><article key={n.id} className={panel+' flex flex-wrap items-center justify-between gap-3 '+(!n.read?'border-l-4 border-l-blue-600':'')}>
      <div><Link to={n.destination} className="font-semibold hover:underline">{n.message}</Link>
        <p className="text-sm text-slate-500">{new Date(n.createdAt).toLocaleString()}</p></div>
      {!n.read && <Button variant="outline" disabled={mark.isPending} onClick={()=>mark.mutate(n.id)}>Mark as read</Button>}</article>)}
    <div className="flex gap-3"><Button disabled={!page} onClick={()=>setPage(page-1)}>Previous</Button>
      <Button disabled={list.data?.items.length!==20} onClick={()=>setPage(page+1)}>Next</Button></div>
  </section>
}

type Review={id:string;bookingId:string;item:string;rating:number;text:string;state:string}
export function ReviewForm({booking,review}:{booking?:string;review?:Review}){
  const {token}=useAuth()
  const cache=useQueryClient()
  const save=useMutation({mutationFn:(data:FormData)=>request(review?'/me/reviews/'+review.id:'/me/bookings/'+booking+'/review',
    review?'PUT':'POST',{rating:Number(data.get('rating')),text:data.get('text')},token),
    onSuccess:()=>cache.invalidateQueries({queryKey:['reviews']})})
  if(save.isSuccess)return <Link className="text-blue-700" to="/me/reviews">Submitted for moderation · My reviews</Link>
  return <form className="grid gap-3" onSubmit={e=>{e.preventDefault();save.mutate(new FormData(e.currentTarget))}}>
    <label>Rating<select name="rating" className={field} defaultValue={review?.rating??5}>{[5,4,3,2,1].map(r=><option key={r} value={r}>{r} / 5</option>)}</select></label>
    <label>Your experience<textarea className={field} name="text" required maxLength={2000} defaultValue={review?.text}/></label>
    <p className="text-sm text-slate-600">New and edited reviews need approval before publication.</p>
    <Button type="submit" disabled={save.isPending}>{review?'Update review':'Submit review'}</Button>
    {save.error && <ErrorText error={save.error}/>}
  </form>
}
export function Reviews({scope}:{scope:string}){
  const [page,setPage]=useState(0)
  const [state,setState]=useState('')
  const {user,token}=useAuth()
  const cache=useQueryClient()
  const admin=scope==='admin',personal=scope==='me'
  const list=useQuery({queryKey:['reviews',user?.id,scope,page,state],queryFn:()=>request<{items:Review[];totalElements:number;average:number|null}>(
    '/'+scope+'/reviews?page='+page+(state?'&state='+state:''),'GET',undefined,token)})
  const moderate=useMutation({mutationFn:({id,data}:{id:string;data:FormData})=>request('/admin/reviews/'+id+'/moderation','PUT',Object.fromEntries(data),token),
    onSuccess:()=>cache.invalidateQueries({queryKey:['reviews']})})
  return <section className="grid min-w-0 gap-4"><h2 className="text-2xl font-bold">{admin?'Review moderation':personal?'My reviews':'Verified reviews'}</h2>
    {admin && <select aria-label="Moderation status" className={field} value={state} onChange={e=>{setPage(0);setState(e.target.value)}}>
      <option value="">All states</option><option>PENDING</option><option>PUBLISHED</option><option>HIDDEN</option></select>}
    {list.isPending && <p>Loading reviews…</p>}{list.error && <ErrorText error={list.error}/>}
    {moderate.error && <ErrorText error={moderate.error}/>}
    {list.data && <>
      {!list.data.items.length && <p className={panel}>No reviews here yet.</p>}
      {!admin&&!personal&&list.data.average!=null&&<strong>★ {list.data.average.toFixed(1)} · {list.data.totalElements} reviews</strong>}
      {list.data.items.map(r=><article className={panel+' grid gap-3 break-words'} key={r.id}>
        <strong className="flex items-center gap-2"><Star size={17} className="fill-amber-400 text-amber-500"/>{r.rating}/5 {r.item} {(admin||personal)&&r.state}</strong>
        <p>{r.text}</p>
        {personal&&<details><summary className="cursor-pointer text-blue-700">Edit review</summary><ReviewForm review={r}/></details>}
        {admin&&<form className="grid gap-2" onSubmit={e=>{e.preventDefault();moderate.mutate({id:r.id,data:new FormData(e.currentTarget)})}}>
          <select name="state" aria-label="Decision" className={field}><option>PUBLISHED</option><option>HIDDEN</option></select>
          <input name="reason" aria-label="Reason" maxLength={500} required className={field} placeholder="Moderation reason"/>
          <Button type="submit" disabled={moderate.isPending}>Save decision</Button></form>}
      </article>)}
      {list.data.totalElements>10&&<Pagination page={page} size={10} total={list.data.totalElements} go={setPage}/>}
    </>}
  </section>
}
