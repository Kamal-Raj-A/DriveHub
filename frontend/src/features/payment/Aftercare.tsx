import {useState} from 'react'
import {Link} from 'react-router'
import {useMutation,useQuery,useQueryClient} from '@tanstack/react-query'
import {Button} from '@/components/ui/button'
import {ErrorText} from '@/components/QueryFeedback'
import {field,money,panel} from '../catalog/model'
import {useAuth} from '../auth/context'
import {request} from '../auth/api'

export function Receipt({id}:{id:string}){
 const {token}=useAuth()
 const pdf=useMutation({mutationFn:async()=>{
  const base=(import.meta.env.VITE_API_BASE_URL||'/api/v1').replace(/\/$/,'')
  const res=await fetch(base+'/me/bookings/'+id+'/receipt',{cache:'no-store',headers:{Authorization:'Bearer '+token}})
  if(!res.ok)throw Error('Receipt unavailable for this payment.')
  const a=document.createElement('a')
  a.href=URL.createObjectURL(await res.blob());a.download='DriveHub-'+id+'.pdf';a.click()
  setTimeout(()=>URL.revokeObjectURL(a.href),15000)
 }})
 return <div className="mt-2"><Button variant="outline" disabled={pdf.isPending} onClick={()=>pdf.mutate()}>Download receipt</Button>{pdf.error&&<ErrorText error={pdf.error}/>}</div>
}
export function CancelPaid({id,total}:{id:string;total:number}){
 const {token}=useAuth(),cache=useQueryClient()
 const cancel=useMutation({mutationFn:(reason:string)=>request('/me/bookings/'+id+'/refund','POST',{reason},token),
 onSuccess:()=>cache.invalidateQueries()})
 return <details className={panel}><summary className="cursor-pointer font-bold text-blue-700">Cancel and request refund</summary>
 <form className="mt-3 grid gap-3" onSubmit={e=>{e.preventDefault();if(confirm('Cancel this booking and release its reservation?'))cancel.mutate(String(new FormData(e.currentTarget).get('reason')) )}}>
 <label>Reason for cancellation<textarea name="reason" className={field} required maxLength={500}/></label>
 <p>Full simulated refund · {money(total/100)}. Cancellation releases the reservation immediately. Refund approval is separate.</p>
 <Button type="submit" disabled={cancel.isPending}>Submit refund request</Button>{cancel.error&&<ErrorText error={cancel.error}/>}</form></details>
}
type Item={id:string;bookingId:string;payment:string;amountMinor:number;stage:string;reason:string;decision:string;at:string}
function Decide({item}:{item:Item}){
 const {token}=useAuth(),cache=useQueryClient()
 const [note,set]=useState(''),[show,toggle]=useState(false)
 const path='/admin/refunds/'+item.id
 const history=useQuery({queryKey:['refund-events',item.id,item.stage],enabled:show,queryFn:()=>request<{note:string;stage:string;at:string}[]>(path,'GET',undefined,token)})
 const update=useMutation({mutationFn:(stage:string)=>request(path,'PUT',{stage,note},token),onSuccess:()=>{set('');return cache.invalidateQueries()}})
 const actions=item.stage==='REQUESTED'?['APPROVED','REJECTED']:item.stage==='APPROVED'?['REFUNDED']:[]
 return <div className="grid gap-2">
 <button className="text-left text-blue-700" onClick={()=>toggle(!show)}>Decision history</button>
 {show&&history.data?.map(h=><p key={h.stage}>{new Date(h.at).toLocaleString()} · {h.stage} · {h.note}</p>)}
 {actions.length>0&&<label>Decision reason<input value={note} onChange={e=>set(e.target.value)} maxLength={500} className={field}/></label>}
 {actions.map(stage=><Button key={stage} variant="outline" disabled={!note.trim()||update.isPending} onClick={()=>{if(confirm('Record '+stage+' in this simulation?'))update.mutate(stage)}}>{stage==='REFUNDED'?'Confirm simulated completion':stage==='APPROVED'?'Approve refund':'Reject refund'}</Button>)}
 {update.error&&<ErrorText error={update.error}/>}</div>
}
export function Refunds({admin}:{admin:boolean}){
 const {user,token}=useAuth(),[page,set]=useState(0)
 const area=admin?'/admin':'/me'
 const list=useQuery({queryKey:['refunds',admin,user?.id,page],queryFn:()=>request<Item[]>(area+'/refunds?page='+page,'GET',undefined,token),refetchInterval:20000})
 return <section className="grid gap-3"><h2 className="text-2xl font-bold">Simulated refunds</h2>
 {list.error&&<ErrorText error={list.error}/>}
 {!list.data?.length&&<p>Eligible future reservations can be cancelled from booking details.</p>}
 {list.data?.map(item=><article className={panel+' grid gap-2 break-words'} key={item.id}>
 <Link className="text-blue-700" to={area+'/bookings/'+item.bookingId}>Booking #{item.bookingId}</Link>
 <strong>{money(item.amountMinor/100)} · {item.stage}</strong>
 <p>{item.payment} · {item.reason||'Paid cancellation'}</p><p>{item.decision}</p>
 {admin&&<Decide item={item}/>}</article>)}
 {(page>0||list.data?.length===25)&&<div><Button disabled={!page} onClick={()=>set(page-1)}>Previous</Button><Button disabled={list.data?.length!==25} onClick={()=>set(page+1)}>Next</Button></div>}
 </section>
}
