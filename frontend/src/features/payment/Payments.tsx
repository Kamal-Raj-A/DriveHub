import {Receipt,Refunds} from './Aftercare'
import {useLocation} from 'react-router'
import {useEffect,useRef} from 'react'
import { DemoNotice,useCheckout } from './Status'
import { Link } from 'react-router'
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Button } from '@/components/ui/button'
import { ErrorText } from '@/components/QueryFeedback'
import { useAuth } from '@/features/auth/context'
import { request } from '@/features/auth/api'
import { field, panel, money } from '@/features/catalog/model'

type Callback = { razorpay_payment_id:string; razorpay_order_id:string; razorpay_signature:string }
type Order = { state:string; providerOrderId:string; keyId:string; amountMinor:number; currency:string }
type Options = { key:string; order_id:string; amount:number; currency:string; name:string; description:string;
  handler:(response:Callback)=>void; modal:{ondismiss:()=>void} }
type Widget = { open:()=>void; on:(event:string,handler:()=>void)=>void }
declare global { interface Window { Razorpay?: new(options:Options)=>Widget } }
let loading:Promise<void>|undefined
async function loadCheckout() {
  if(window.Razorpay) return
  if(!loading) loading=new Promise<void>((resolve,reject)=>{
    const script=document.createElement('script')
    script.src='https://checkout.razorpay.com/v1/checkout.js'
    const timer=window.setTimeout(failed,15000)
    function failed() {window.clearTimeout(timer);script.remove();loading=undefined;reject(new Error('Checkout could not load. Retry when connected.'))}
    script.onload=()=>{if(!window.Razorpay){failed();return}window.clearTimeout(timer);resolve()}
    script.onerror=failed
    document.head.appendChild(script)
  })
  await loading
}
export function PayNow({booking}:{booking:string}) {
  const {token}=useAuth()
  const cache=useQueryClient()
  const checkout=useCheckout()
  const [message,setMessage]=useState('')
  const pay=useMutation({mutationFn:async()=>{
    setMessage('Preparing Test Mode checkout…')
    const base='/me/bookings/'+booking
    const order=await request<Order>(base+'/payment-order','POST',undefined,token)
    if(order.state!=='READY') {setMessage('DriveHub is checking the original order. Retry shortly.');return}
    await loadCheckout()
    const Checkout=window.Razorpay
    if(!/^rzp_test_[a-zA-Z0-9]+$/.test(order.keyId))throw new Error('Only test checkout is supported.')
    if(!Checkout) throw new Error('Checkout is unavailable.')
    const result=await new Promise<Callback|undefined>(resolve=>{
      const widget=new Checkout({key:order.keyId,order_id:order.providerOrderId,amount:order.amountMinor,currency:order.currency,
        name:'DriveHub',description:'Reservation #'+booking,handler:resolve,modal:{ondismiss:()=>resolve(undefined)}})
      widget.on('payment.failed',()=>setMessage('Payment attempt failed. Retry in Checkout while your hold is active.'))
      setMessage('Complete payment in Razorpay Test Mode.')
      widget.open()
    })
    if(!result) {setMessage('Checkout closed. Your booking status will refresh.');return}
    setMessage('Verifying payment with Razorpay…')
    const verified=await request<{disposition:string}>(base+'/payment-verification','POST',{
      razorpay_payment_id:result.razorpay_payment_id,razorpay_order_id:result.razorpay_order_id,razorpay_signature:result.razorpay_signature
    },token)
    setMessage(verified.disposition==='PROCESSED'?'Payment verified.':verified.disposition==='REVIEW'?'Payment is under review.':'Awaiting provider capture.')
  },onError:()=>setMessage('Check your booking status before retrying.'),onSettled:()=>Promise.all(['bookings','payments','cases'].map(k=>cache.invalidateQueries({queryKey:[k]})))})
  const location=useLocation()
  const auto=useRef(!!location.state?.checkout)
  useEffect(()=>{
    if(auto.current&&checkout.data?.available&&!checkout.error){
      auto.current=false
      window.history.replaceState({...window.history.state,usr:null},'')
      pay.mutate()
    }
  },[checkout.data,checkout.error,pay])
  return <div className="mt-3 grid gap-2"><DemoNotice/>{checkout.data?.available&&!checkout.error&&<Button className="w-full bg-blue-700 py-3 sm:w-56" disabled={pay.isPending} onClick={()=>pay.mutate()}>{pay.isPending?'Processing…':message||pay.error?'Retry test checkout':'Pay Now'}</Button>}<button className="w-fit underline" onClick={()=>void cache.invalidateQueries({queryKey:['bookings']})}>Refresh payment status</button>
    <p role="status">{message}</p>{pay.error && <ErrorText error={pay.error}/>}</div>
}

type Payment={id:string;kind:string;bookingId:string;providerPaymentId:string;providerOrderId:string;amountMinor:number;currency:string;status:string;applied:boolean}
type Review={id:string;bookingId:string|null;reason:string;state:string;providerPaymentId:string|null;providerOrderId:string|null;eventId:string|null;reference:string|null;resolution:string|null}

export function PaymentHistory({admin=false}:{admin?:boolean}) {
  const {token,user}=useAuth()
  const [page,setPage]=useState(0)
  const bookingId=new URLSearchParams(useLocation().search).get("bookingId")
  const list=useQuery({refetchInterval:15000,queryKey:['payments',user?.id,admin,page,bookingId],queryFn:()=>request<Payment[]>((admin?'/admin':'/me')+'/payments?page='+page+(bookingId?'&bookingId='+encodeURIComponent(bookingId):''),'GET',undefined,token)})
  return <section className="grid gap-4"><h1 className="text-3xl font-semibold">{admin?'Platform payments':'Payment history'}</h1>
    <p>Razorpay Test Mode · Applied payments are recorded against their original reservation.</p>
    <Refunds admin={admin}/>{list.isPending && <p role="status">Loading payments…</p>}{list.error && <ErrorText error={list.error}/>}
    {list.data?.length===0 && <p className={panel}>No payments recorded.</p>}
    {list.data?.map(p=><article className={panel} key={p.id}><strong>{p.kind} #{p.bookingId} · {p.currency==='INR'?money(p.amountMinor/100):p.amountMinor+' minor units '+p.currency}</strong>
      <p className="status" data-state={p.applied?'CONFIRMED':''}>{p.status} · {p.applied?'Applied to booking':'Unapplied'}</p><p className="break-all text-sm">{p.providerPaymentId} · {p.providerOrderId}</p><Link className="text-blue-700 underline" to={(admin?'/admin':'/me')+'/bookings/'+p.bookingId}>Booking details</Link>{!admin&&p.applied&&<Receipt id={p.bookingId}/>}</article>)}
    <Pager page={page} next={list.data?.length===25} change={setPage}/>
    {admin && <ReviewQueue/>}</section>
}
function Pager({page,next,change}:{page:number;next:boolean;change:(n:number)=>void}) {
  return <div className="flex items-center gap-3"><Button variant="outline" disabled={!page} onClick={()=>change(page-1)}>Previous</Button>
    <span>Page {page+1}</span><Button variant="outline" disabled={!next} onClick={()=>change(page+1)}>Next</Button></div>
}
function ReviewQueue() {
  const {token}=useAuth()
  const [state,setState]=useState('OPEN'),[page,setPage]=useState(0)
  const cache=useQueryClient()
  const list=useQuery({queryKey:['cases',state,page],queryFn:()=>request<Review[]>('/admin/payment-cases?state='+state+'&page='+page,'GET',undefined,token)})
  const action=useMutation({mutationFn:({id,body}:{id:string;body?:Record<string,string|boolean>})=>request('/admin/payment-cases/'+id+
    (body?'/resolution':'/reconcile'),body?'PUT':'POST',body,token),onSuccess:()=>cache.invalidateQueries({queryKey:['cases']})})
  return <section className="grid gap-4"><h2 className="text-2xl font-semibold">Reconciliation and refund reviews</h2>
    <label>Case status<select className={field} value={state} onChange={e=>{setState(e.target.value);setPage(0)}}><option>OPEN</option><option>RESOLVED</option></select></label>
    {list.isPending && <p>Loading cases…</p>}{list.error && <ErrorText error={list.error}/>}
    {action.error && <ErrorText error={action.error}/>}
    {list.data?.filter(c=>c.reason!=='PAID_CANCELLATION').length===0 && <p className={panel}>No cases in this queue.</p>}
    {list.data?.filter(c=>c.reason!=='PAID_CANCELLATION').map(c=><div key={c.id} className={panel+' grid gap-2'}><strong>Case #{c.id} · {c.reason.replaceAll('_',' ')}</strong>
      <p className="break-all">{[c.bookingId && 'Booking #'+c.bookingId,c.providerOrderId,c.providerPaymentId,c.eventId].filter(Boolean).join(' · ')}</p>
      {c.state==='OPEN'?<><Button className="w-fit" disabled={action.isPending} onClick={()=>action.mutate({id:c.id})}>Retry reconciliation</Button>
        <form className="grid gap-2" onSubmit={e=>{e.preventDefault();const data=new FormData(e.currentTarget);
          action.mutate({id:c.id,body:{refundConfirmed:data.has('refund'),reference:String(data.get('reference')),note:String(data.get('note'))}})}}>
          <label>Dashboard reference<input required maxLength={120} name="reference" className={field}/></label>
          <label>Resolution note<input required maxLength={500} name="note" className={field}/></label>
          {c.reason==='PAID_CANCELLATION'&&<label><input type="checkbox" name="refund"/> I verified the full Test Mode refund in Razorpay</label>}
          <Button type="submit" variant="outline" className="w-fit" disabled={action.isPending}>Record reviewed outcome</Button></form></>:
        <p>{c.resolution} · {c.reference}</p>}</div>)}
    <Pager page={page} next={list.data?.length===25} change={setPage}/></section>
}
