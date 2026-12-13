import { Link,useNavigate } from 'react-router'
import { ArrowUpRight,CalendarCheck,LockKeyhole,MapPin,Search,ShieldCheck,Wrench } from 'lucide-react'
import { useQuery } from '@tanstack/react-query'
import { request } from '@/features/auth/api'
import { Dates,Image,Loading } from '@/features/catalog/CatalogPages'
import { field,link,money,panel,type Car,type Page } from '@/features/catalog/model'
import { ErrorText } from '@/components/QueryFeedback'

type Service={id:string;name:string;vendor:string;city:string;priceMinor:number;durationMinutes:number}
export function LandingPage(){
  const navigate=useNavigate()
  const cars=useQuery({queryKey:['cars','featured'],queryFn:()=>request<Page<Car>>('/cars?size=3&sort=RECENT')})
  const services=useQuery({queryKey:['services','featured'],queryFn:()=>request<Page<Service>>('/services?size=3')})
  return <div className="grid gap-12">
    <div>
      <section className="relative isolate overflow-hidden rounded-3xl bg-[#081b3a] text-white">
        <img className="bottom-0 right-0 -z-10 w-full object-cover object-right md:absolute md:h-full md:w-[64%]" src="/coast.svg" alt="Silver car on a mountain highway at sunset"/>
        <div className="absolute inset-0 -z-10 hidden bg-gradient-to-r from-[#081b3a] via-[#081b3a]/30 to-transparent md:block"/>
        <div className="px-6 py-9 md:w-[54%] md:px-10 md:py-16 lg:px-14 lg:py-20">
          <p className="text-xs font-bold uppercase tracking-[.22em] text-blue-200">Rentals &amp; workshop care</p>
          <h1 className="mt-5 text-5xl font-extrabold leading-[1.04] tracking-[-.055em] lg:text-7xl">Where to<br/>next?</h1>
          <p className="mt-5 max-w-sm text-lg text-blue-100">Find a car for the weekend or book a workshop visit for your own.</p>
          <div className="mt-7 flex flex-wrap gap-3"><Link className={link} to="/cars">Rent a Car</Link>
            <Link className="rounded-lg border border-white/50 bg-slate-950/30 px-4 py-2 font-semibold" to="/services">Book a Service</Link></div>
        </div>
      </section>
      <form className="relative mx-3 -mt-4 grid items-end gap-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-xl shadow-blue-950/5 sm:grid-cols-2 md:mx-7 lg:-mt-8 lg:grid-cols-[1fr_1fr_1fr_auto]"
        onSubmit={e=>{e.preventDefault();const q=new URLSearchParams();for(const [k,v] of new FormData(e.currentTarget))if(String(v).trim())q.set(k,String(v).trim());navigate('/cars?'+q)}}>
        <label className="grid gap-1 text-sm"><span className="flex items-center gap-1"><MapPin size={15}/>Pickup city</span>
          <input className={field} placeholder="Enter city" name="city" maxLength={100}/></label>
        <Dates/><button className={link+' flex items-center justify-center gap-2 py-3'}><Search size={18}/>Search cars</button>
      </form>
    </div>
    <section><Title title="Recently added cars" to="/cars"/>
      {cars.isPending&&<Loading/>}{cars.error&&<ErrorText error={cars.error}/>}
      {cars.data?.items.length===0&&<p className={panel}>No published vehicles available yet.</p>}
      <div className="grid gap-5 md:grid-cols-3">{cars.data?.items.map(c=><Link to={'/cars/'+c.id} key={c.id} className="overflow-hidden rounded-2xl border border-slate-200 bg-white hover:shadow-lg">
        <Image car={c}/><div className="grid gap-2 p-5"><h3 className="text-xl font-bold">{c.make} {c.model}</h3>
        <p className="text-sm text-slate-600">{c.city} · {c.seats} seats · {c.transmission}</p><strong className="text-blue-700">{money(c.dailyPrice)} / day</strong></div></Link>)}</div>
    </section>
    <section><Title title="Workshop services" to="/services"/>
      {services.isPending&&<Loading/>}{services.error&&<ErrorText error={services.error}/>}
      {services.data?.items.length===0&&<p className={panel}>No workshops have published services yet.</p>}
      <div className="grid gap-5 md:grid-cols-3">{services.data?.items.map(s=><Link key={s.id} className={panel+' grid gap-2 hover:shadow-lg'} to={'/services/'+s.id}>
        <Wrench className="text-blue-600"/><h3 className="text-xl font-bold">{s.name}</h3><p>{s.vendor} · {s.city}</p>
        <strong>{money(s.priceMinor/100)} · {s.durationMinutes} min</strong></Link>)}</div>
    </section>
    <section className="rounded-3xl bg-slate-950 p-7 text-white lg:p-12"><h2 className="text-3xl font-bold">How DriveHub works</h2>
      <div className="mt-8 grid gap-7 md:grid-cols-3">{[ShieldCheck,CalendarCheck,LockKeyhole].map((Icon,i)=><article key={i}>
        <Icon className="mb-4 text-blue-300"/><strong>{['01   Choose a vendor','02   Reserve your time','03   Pay and track'][i]}</strong>
        <p className="mt-2 text-blue-100">{['Compare approved listings and reviews from completed bookings.','Check the price and hold available dates or a workshop slot for 15 minutes.','Use Razorpay Test Mode. Follow verified payment and booking updates in your account.'][i]}</p></article>)}</div>
    </section>
  </div>
}
function Title({title,to}:{title:string;to:string}){
  return <div className="mb-5 flex items-center justify-between gap-3"><h2 className="text-3xl font-bold">{title}</h2>
    <Link className="flex shrink-0 items-center gap-1 font-semibold text-blue-700" to={to}>View all <ArrowUpRight size={17}/></Link></div>
}
