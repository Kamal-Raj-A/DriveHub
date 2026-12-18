import {useState} from 'react'
import {Link,useNavigate,useSearchParams} from 'react-router'
import {useQuery,useMutation,useQueryClient} from '@tanstack/react-query'
import {Button} from '@/components/ui/button'
import {ErrorText} from '@/components/QueryFeedback'
import {useAuth} from '../auth/context'
import {request} from '../auth/api'
import {field,panel,money} from '../catalog/model'
import {DemoNotice,useCheckout} from '../payment/Status'

type Option={id:string;start:string;location:string;minutes:number}
type Entry={reference:string;workshop:string;city:string;vehicle:string;description:string;preferred:string;status:string;version:number;service:string;minutes:number;labour:number;parts:number;expires:string;reason:string;bookingId:string;bookingStatus:string;options:Option[]}
type Area='me'|'vendor'|'admin'
const time=(v:string)=>new Date(v).toLocaleString('en-IN',{timeZone:'Asia/Kolkata',dateStyle:'medium',timeStyle:'short'})+' IST'
const slotText=(o:Option)=>time(o.start)+' · '+o.location+' · '+o.minutes+' min'
export function CustomForm(){
 const {token,user}=useAuth()
 const navigate=useNavigate()
 const [city,select]=useState('')
 const [today]=useState(()=>new Date(Date.now()+19800000).toISOString().slice(0,10))
 const [reference]=useState(()=>crypto.randomUUID())
 const workshops=useQuery({queryKey:['workshops'],queryFn:()=>request<{id:string;city:string;name:string}[]>('/workshops')})
 const submit=useMutation({mutationFn:(data:FormData)=>request('/me/requests','POST',{...Object.fromEntries(data),reference,year:Number(data.get('year'))||null},token),
 onSuccess:()=>navigate('/me/requests?ref='+reference)})
 return <section className={panel}>
 <h2 className="text-xl font-bold">Need something else?</h2>
 <p className="mb-4 text-slate-600">Ask a workshop for an estimate. No payment or reservation until you accept a time.</p>
 {workshops.error&&<ErrorText error={workshops.error}/>}
 {!user?.roles.includes('CUSTOMER')?<Link className="text-blue-700 underline" to="/login">Sign in as a customer to request a quote</Link>:
 <form className="grid gap-4 sm:grid-cols-2" onSubmit={e=>{e.preventDefault();submit.mutate(new FormData(e.currentTarget))}}>
 <label>City<select required value={city} className={field} onChange={e=>select(e.target.value)}><option value="">Select city</option>{[...new Set(workshops.data?.map(w=>w.city))].map(x=><option key={x}>{x}</option>)}</select></label>
 <label>Workshop<select required name="vendorId" className={field}><option value="">Choose workshop</option>{workshops.data?.filter(w=>w.city===city).map(w=><option key={w.id} value={w.id}>{w.name}</option>)}</select></label>
 <label>Manufacturer<input name="make" required maxLength={60} className={field}/></label>
 <label>Model<input name="model" required maxLength={60} className={field}/></label>
 <label>Year (optional)<input type="number" name="year" min="1900" max={new Date().getFullYear()+1} className={field}/></label>
 <label>Preferred date<input name="preferred" type="date" required className={field} min={today}/></label>
 <label className="sm:col-span-2">What needs attention?<textarea name="description" required minLength={10} maxLength={1500} className={field} rows={4} placeholder="My AC stops cooling after 15 minutes. Please check for leaks."/></label>
 {submit.error&&<ErrorText error={submit.error}/>}<Button type="submit" disabled={submit.isPending}>{submit.isPending?'Sending…':'Request a quote'}</Button></form>}
 </section>
}
export function Requests({area}:{area:Area}){
 const {user,token}=useAuth()
 const [params]=useSearchParams()
 const [status,setStatus]=useState(''),[shop,setShop]=useState(''),[page,setPage]=useState(0)
 const ref=params.get('ref')
 const qs=new URLSearchParams({page:String(page),...(ref?{reference:ref}:{}),...(shop?{workshop:shop}:{}),...(status?{status}:{})})
 const list=useQuery({queryKey:['requests',area,user?.id,qs.toString()],queryFn:()=>request<Entry[]>('/'+area+'/requests?'+qs,'GET',undefined,token),refetchInterval:30000})
 return <section className="grid gap-4">
 <h1 className="text-3xl font-bold">{area==='me'?'My service requests':'Service requests'}</h1>
 {ref?<Link to={'/'+area+'/requests'} className="text-blue-700">View all requests</Link>:<div className="grid gap-3 sm:grid-cols-2">
 <label>Status<select className={field} onChange={e=>{setStatus(e.target.value);setPage(0)}}><option value="">All requests</option>{'REQUESTED UNDER_REVIEW QUOTED ACCEPTED BOOKED DECLINED REJECTED EXPIRED CANCELLED'.split(' ').map(x=><option key={x}>{x}</option>)}</select></label>
 {area==='admin'&&<label>Workshop name<input className={field} onChange={e=>{setShop(e.target.value);setPage(0)}}/></label>}</div>}
 {area==='me'&&<Link className="text-blue-700 underline" to="/services?category=OTHER">Request a new estimate</Link>}
 {list.isPending&&<p role="status">Loading requests…</p>}{list.error&&<ErrorText error={list.error}/>}
 {list.data?.length===0&&<p className={panel}>No matching requests yet.</p>}
 {list.data?.map(q=><RequestCard key={q.reference+q.version+q.status} q={q} area={area}/>)}
 {!ref&&<div className="flex gap-4"><Button disabled={!page} onClick={()=>setPage(page-1)}>Previous</Button><Button disabled={list.data?.length!==25} onClick={()=>setPage(page+1)}>Next</Button></div>}
 </section>
}
function RequestCard({area,q}:{area:Area;q:Entry}){
 const {token}=useAuth()
 const nav=useNavigate(),cache=useQueryClient()
 const [slot,select]=useState(''),[reason,setReason]=useState(''),[expanded,toggle]=useState(false)
 const checkout=useCheckout()
 const vendor=area==='vendor',open=['REQUESTED','UNDER_REVIEW'].includes(q.status),quoted=q.status==='QUOTED'
 const url='/'+area+'/requests/'+q.reference
 const history=useQuery({queryKey:['history',q.reference,q.version],enabled:expanded&&area==='admin',queryFn:()=>request<{state:string;at:string;details:string}[]>(url+'/history','GET',undefined,token)})
 const update=useMutation({mutationFn:({action,offer}:{action:string;offer?:object})=>request<{bookingId?:string}|undefined>(url+(offer?'/quote':'/decision'),offer?'PUT':'POST',offer?{...offer,version:q.version}:{action,version:q.version,slot:slot||null,reason:reason||null},token),
 onSuccess:data=>{void cache.invalidateQueries({queryKey:['requests']});void cache.invalidateQueries({queryKey:['options']});if(data?.bookingId)nav('/me/bookings/'+data.bookingId,{state:{checkout:true}})}})
 const act=(action:string)=>{if(window.confirm('Confirm '+action.toLowerCase()+' for this request?'))update.mutate({action})}
 return <article className={panel+' grid min-w-0 gap-3 break-words'}>
 <span className="text-xs font-bold uppercase tracking-wide text-blue-700">{q.status.replace('_',' ')} · {q.workshop}, {q.city}</span>
 <h2 className="text-xl font-bold">{q.vehicle} <span className="inline-block text-base font-normal">{q.preferred}</span></h2>
 <small className="break-all">Request {q.reference} · v{q.version}</small><p>{q.description}</p>
 {q.reason&&<p>{q.reason}</p>}
 {q.service&&<div className="grid gap-2 rounded-xl bg-slate-50 p-4"><b>{q.service} · {q.minutes} min</b>
 <p>Labour {money(q.labour/100)} + parts {money(q.parts/100)}</p><strong>Total {money((q.parts+q.labour)/100)}</strong><p>Quote expires {time(q.expires)}</p>
 {q.options.map(o=><label key={o.id}>{area==='me'&&quoted&&<input type="radio" name={q.reference} onChange={()=>select(o.id)}/>} {slotText(o)}</label>)}</div>}
 {q.bookingId&&<Link className="text-blue-700 underline" to={'/'+area+'/bookings/'+q.bookingId}>Booking #{q.bookingId} · {q.bookingStatus}</Link>}
 {area==='admin'&&<><button className="text-left text-blue-700" onClick={()=>toggle(!expanded)}>Quotation history</button>{expanded&&history.data?.map(h=><p key={h.at}>{time(h.at)} · {h.state} · {h.details}</p>)}{q.bookingId&&<Link to={'/admin/payments?bookingId='+q.bookingId}>Inspect payment</Link>}</>}
 {area==='me'&&q.status==='EXPIRED'&&<p>The deadline passed. Request a fresh estimate to book another time.</p>}
 <fieldset disabled={update.isPending} className="grid min-w-0 gap-3">
 {area==='me'&&quoted&&<><DemoNotice/><Button disabled={!slot||!checkout.data?.available||!!checkout.error} onClick={()=>act('ACCEPT')}>Accept and reserve selected time</Button><Button variant="outline" onClick={()=>act('DECLINE')}>Decline quotation</Button></>}
 {area==='me'&&(open||quoted)&&<Button variant="outline" onClick={()=>act('CANCEL')}>Cancel request</Button>}
 {vendor&&open&&<>{q.status==='REQUESTED'&&<Button onClick={()=>act('REVIEW')}>Start review</Button>}
 <label>Rejection reason<input className={field} maxLength={500} value={reason} onChange={e=>setReason(e.target.value)}/></label>
 <Button variant="outline" disabled={!reason.trim()} onClick={()=>act('REJECT')}>Reject request</Button></>}
 {vendor&&(open||quoted)&&<OfferForm send={offer=>update.mutate({action:'QUOTE',offer})}/>}
 </fieldset>{update.error&&<ErrorText error={update.error}/>}
 </article>
}
function OfferForm({send}:{send:(body:object)=>void}){
 const {token,user}=useAuth()
 const [minutes,setMinutes]=useState(30),[labour,setLabour]=useState(0),[parts,setParts]=useState(0)
 const slots=useQuery({queryKey:['options',user?.id],queryFn:()=>request<Option[]>('/vendor/request-options','GET',undefined,token)})
 return <details><summary className="cursor-pointer font-bold text-blue-700">Prepare quotation</summary>
 <form className="mt-4 grid gap-3" onSubmit={e=>{e.preventDefault();const data=new FormData(e.currentTarget)
 send({service:data.get('service'),minutes,labour,parts,expires:new Date(data.get('expires')+':00+05:30').toISOString(),slots:data.getAll('slots')})}}>
 <label>Service details<input name="service" required maxLength={150} className={field}/></label>
 <label>Estimated minutes<input type="number" min="5" max="480" required defaultValue={30} className={field} onChange={e=>setMinutes(Number(e.target.value))}/></label>
 <label>Labour (INR)<input required type="number" min="0" step="0.01" className={field} onChange={e=>setLabour(Math.round(+e.target.value*100))}/></label>
 <label>Parts (INR)<input type="number" min="0" step="0.01" className={field} onChange={e=>setParts(Math.round(+e.target.value*100))}/></label>
 <strong>Total {money((labour+parts)/100)}</strong>
 <label>Expiry (IST)<input type="datetime-local" name="expires" required className={field}/></label>
 <p>Choose 1–6 open workshop appointments. Publish additional times in My Services.</p>
 <div className="grid max-h-52 gap-2 overflow-auto">{slots.data?.filter(o=>o.minutes>=minutes).map(o=><label key={o.id}><input type="checkbox" name="slots" value={o.id}/> {slotText(o)}</label>)}</div>
 {slots.error&&<ErrorText error={slots.error}/>}<Button type="submit">Send quotation</Button>
 </form></details>
}
