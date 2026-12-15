import { useState } from 'react'
import { Link } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { Area,AreaChart,ResponsiveContainer,Tooltip,XAxis,YAxis } from 'recharts'
import { useAuth } from './context'
import { request } from './api'
import { ErrorText } from '@/components/QueryFeedback'
import { field,money,panel,type Page } from '@/features/catalog/model'

type Report={counts:Record<string,number>;statuses:Record<string,number>;trend:{day:string;gross:number}[]}
type Entry={id:string;kind:string;vehicle:string;service:string;status:string;totalMinor:number;startsAt:string}
const financial=['Gross captured','Net revenue','Confirmed refunds','Pending refund review']
function Activity({area,kind}:{area:string;kind?:string}){
  const {token,user}=useAuth()
  const path='/'+area+'/bookings'
  const query=kind?'kind='+kind+'&status=CONFIRMED&upcoming=true':''
  const list=useQuery({queryKey:['bookings',user?.id,area,'recent',kind],queryFn:()=>request<Page<Entry>>(path+'?size=5&'+query,'GET',undefined,token)})
  return <section className={panel+' grid gap-3'}><div className="flex flex-wrap justify-between gap-2">
    <h2 className="text-xl font-bold">{kind?kind==='RENTAL'?'Upcoming rentals':'Upcoming appointments':'Recent bookings'}</h2>
    <Link className="text-blue-700" to={query ? path+'?'+query : path}>View all →</Link></div>
    {list.error&&<ErrorText error={list.error}/>}{list.isPending&&<p>Loading activity…</p>}
    {list.data?.items.length===0&&<p className="text-slate-600">No bookings to show.</p>}
    {list.data?.items.map(b=><Link to={path+'/'+b.id} key={b.id} className="flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 py-3 hover:text-blue-700">
      <div><strong>{b.vehicle??b.service}</strong><p className="text-xs text-slate-600">{b.kind} · {new Date(b.startsAt).toLocaleDateString('en-IN',{timeZone:'Asia/Kolkata'})}</p></div>
      <span className="status" data-state={b.status}>{b.status}</span><strong>{money(b.totalMinor/100)}</strong>
    </Link>)}
  </section>
}
export function Customer(){
  return <div className="mt-6 grid gap-5">
    <nav className="flex flex-wrap gap-2">{['PENDING','CONFIRMED','COMPLETED','CANCELLED','EXPIRED'].map(s=>
      <Link key={s} className="status" data-state={s} to={'/me/bookings?status='+s}>{s==='PENDING'?'Pending payments':s}</Link>)}
      <Link className="status" to="/me/payments">Payment history</Link><Link className="status" to="/me/reviews">My reviews</Link>
      <Link className="status" to="/notifications">Notifications</Link></nav>
    <div className="grid gap-4 md:grid-cols-2"><Activity area="me" kind="RENTAL"/><Activity area="me" kind="SERVICE"/></div>
    <Activity area="me"/>
  </div>
}
export function Insights({area}:{area:'admin'|'vendor'}){
  const {user,token}=useAuth()
  const [from,setFrom]=useState(''),[to,setTo]=useState('')
  const params=new URLSearchParams({...from&&{from},...to&&{to}})
  const report=useQuery({queryKey:['report',area,user?.id,from,to],queryFn:()=>request<Report>('/'+area+'/dashboard?'+params,'GET',undefined,token)})
  const data=report.data
  return <div className="mt-6 grid min-w-0 gap-5">
    <div className="grid gap-4 rounded-2xl bg-slate-950 p-5 text-white md:grid-cols-[1fr_auto_auto]">
      <div><h2 className="text-xl font-semibold">Test Mode revenue</h2><p className="text-sm text-blue-100">Filter by booking creation date in IST. Inventory and open exceptions are current. No bank settlements or payouts.</p></div>
      <label>From<input className={field} type="date" value={from} onChange={e=>setFrom(e.target.value)}/></label>
      <label>Through<input className={field} type="date" value={to} onChange={e=>setTo(e.target.value)}/></label>
    </div>
    {report.isPending && <p>Calculating totals…</p>}{report.error&&<ErrorText error={report.error}/>}
    {data&&<>
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {Object.entries(data.counts).map(([label,value])=><article key={label} className={'rounded-xl border border-slate-200 p-4 '+(financial.includes(label)?'bg-blue-50':'bg-white')}>
          <p className="text-sm font-medium text-slate-600">{label}</p>
          <strong className="mt-1 block break-all text-2xl tabular-nums">{financial.includes(label)?money(value/100):value}</strong>
        </article>)}
      </div>
      <div className="flex flex-wrap gap-2">{Object.entries(data.statuses).map(([s,v])=><span key={s} className="status" data-state={s}>{s} · {v}</span>)}</div>
      <div className={panel+' min-w-0'}><h2 className="mb-4 font-bold">Gross captures by booking day · Test INR · Latest 90 capture days</h2>
        {!data.trend.length?<p>No captures in this period.</p>:<ResponsiveContainer width="100%" height={230}>
          <AreaChart data={data.trend.map(p=>({...p,amount:p.gross/100}))}><XAxis dataKey="day" fontSize={11}/><YAxis width={76} fontSize={12}/>
            <Tooltip/><Area dataKey="amount" type="linear" stroke="#1757d7" strokeWidth={3} fill="#dbeafe" dot/></AreaChart>
        </ResponsiveContainer>}
      </div>
    </>}
    <Activity area={area}/>
  </div>
}
