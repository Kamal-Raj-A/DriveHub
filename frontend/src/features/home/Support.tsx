import { Mail,Phone,ExternalLink,MapPin } from 'lucide-react'
import { Link } from 'react-router'

const env=import.meta.env
const email=env.VITE_SUPPORT_EMAIL||'kamalraj3106@gmail.com'
const phone=env.VITE_SUPPORT_PHONE||'+91 9342286499'
export function Support(){
 return <article className="grid gap-6">
  <section className="rounded-3xl bg-slate-950 p-7 text-white md:p-12">
   <p className="flex items-center gap-2 font-semibold text-blue-300"><MapPin size={18}/> DriveHub · Academic demo</p>
   <h1 className="my-4 text-4xl font-bold">About DriveHub</h1>
   <p className="max-w-2xl leading-7">Our mission is to make renting a car and arranging maintenance easier. Compare local fleets, choose a workshop and track reservations with transparent pricing in one place.</p>
  </section>
  <div className="grid gap-6 md:grid-cols-2">
   <section className="rounded-2xl border bg-white p-6"><h2 className="text-xl font-bold">How it works</h2>
   <ol className="my-4 grid list-decimal gap-3 pl-5"><li>Verify your email and explore <Link className="text-blue-700" to="/cars">cars</Link> or <Link className="text-blue-700" to="/services">services</Link>.</li>
   <li>Check availability or choose Other for a custom estimate. Requesting a quote is free.</li>
   <li>Reserve a date or appointment. Finish test checkout within 15 minutes and check My Bookings for confirmation.</li></ol></section>
   <section id="contact" className="grid gap-3 rounded-2xl bg-blue-50 p-6"><h2 className="text-xl font-bold">Contact us</h2>
   <p>Developer · {env.VITE_DEVELOPER||'Kamal Raj A'}</p>
   <a className="flex items-center gap-2 text-blue-800" href={'mailto:'+email}><Mail size={17}/>{email}</a>
   <a className="flex items-center gap-2 text-blue-800" href={'tel:'+phone.replaceAll(' ','')}><Phone size={17}/>{phone}</a>
   <div className="flex gap-5">{[['LinkedIn',env.VITE_LINKEDIN||'https://www.linkedin.com/in/kamal-raj-a-2a5054290/'],['GitHub',env.VITE_GITHUB||'https://github.com/Kamal-Raj-A']].map(([name,href])=><a key={name} href={href} className="flex items-center gap-2 font-semibold">{name}<ExternalLink size={15}/></a>)}</div></section>
  </div>
  <h2 className="text-2xl font-bold">Frequently asked questions</h2>
  {[['Will I be charged?','No. DriveHub only supports Razorpay Test Mode. Use simulated details only.'],['Checkout closed. What next?','Refresh My Bookings first. If the hold is unpaid and still active, retry. Contact support with your booking number if verification is delayed. Never share passwords or codes.'],['How do cancellations work?','Cancel an unpaid hold in My Bookings. For a paid reservation before its start, request cancellation and a simulated refund review. Track decisions in Payment history.']].map(([q,a])=><details className="rounded-xl border bg-white p-4" key={q}><summary className="cursor-pointer font-semibold">{q}</summary><p className="mt-2">{a}</p></details>)}
 </article>
}
