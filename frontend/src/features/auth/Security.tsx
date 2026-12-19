import { useState,useEffect,type FormEvent } from 'react'
import { Link,useLocation,useNavigate } from 'react-router'
import { Button } from '@/components/ui/button'
import { request } from './api'
import { useAuth } from './context'

const field="w-full min-w-0 mt-1 rounded-lg border border-slate-300 p-3 focus:outline-blue-600"
function Secret({label,name,current=false,onInput}:{label:string;name:string;current?:boolean;onInput?:(value:string)=>void}){
 const [visible,toggle]=useState(false)
 return <div><label htmlFor={name}>{label}</label><div className="relative">
 <input id={name} name={name} required className={field+' pr-16'} autoComplete={current?'current-password':'new-password'}
 type={visible?'text':'password'} onChange={e=>onInput?.(e.target.value)}/>
 <button type="button" className="absolute right-3 top-4 text-sm text-blue-700" aria-label={(visible?'Hide ':'Show ')+label} onClick={()=>toggle(!visible)}>{visible?'Hide':'Show'}</button></div></div>
}
export function PasswordFields({change=false}:{change?:boolean}){
 const [pass,set]=useState(''),[confirm,match]=useState('')
 const length=[...pass].length,bytes=new TextEncoder().encode(pass).length
 const score=length<15||bytes>72||new Set(pass).size<5?0:length<20?1:2
 return <>{change&&<Secret label="Current password" name="current" current/>}
 <Secret label="New password" name="password" onInput={set}/>
 <div className="text-sm text-slate-600" aria-live="polite">
 <div className="mb-2 flex gap-1">{[0,1,2].map(i=><div key={i} className={'h-1 flex-1 rounded '+(!pass||i>score?'bg-slate-200':['bg-red-500','bg-amber-500','bg-emerald-600'][score])}/>)}</div>
 {pass&&<b>{['Weak','Moderate','Strong'][score]} · </b>}Use at least 15 characters. Spaces welcome. {bytes}/72 UTF-8 bytes.</div>
 <Secret label="Confirm new password" name="confirm" onInput={match}/>
 {confirm&&pass!==confirm&&<p role="alert" className="text-red-700">Passwords must match.</p>}</>
}
export function passwordError(form:Record<string,string>){
 if(!form.password.trim()||[...form.password].length<15||new TextEncoder().encode(form.password).length>72)return 'Use at least 15 characters within 72 UTF-8 bytes.'
 return form.password===form.confirm?'':'Passwords must match.'
}

export function Security({mode}:{mode:'verify'|'forgot-password'|'reset-password'|'security'}){
 const navigate=useNavigate()
 const {state,hash}=useLocation()
 const {token,finishPasswordUpdate}=useAuth()
 const verify=mode==='verify',forgot=mode==='forgot-password',change=mode==='security'
 const [reset]=useState(()=>hash.slice(1))
 const [email,setEmail]=useState<string>(state?.email??'')
 const [digits,setDigits]=useState<string[]>(()=>Array(6).fill(''))
 const code=digits.join('')
 const [wait,setWait]=useState(state?.sent?60:0)
 const [requested,setRequested]=useState(false)
 const [busy,setBusy]=useState(false),[done,setDone]=useState(''),[error,setError]=useState('')
 useEffect(()=>{if(hash)window.history.replaceState(window.history.state,'',window.location.pathname)},[hash])
 useEffect(()=>{if(wait){const id=setTimeout(()=>setWait(wait-1),1000);return()=>clearTimeout(id)}},[wait])
 async function send(e:FormEvent<HTMLFormElement>){
  e.preventDefault()
  const form=Object.fromEntries(new FormData(e.currentTarget)) as Record<string,string>
  const resend=(e.nativeEvent as SubmitEvent).submitter?.id==='resend'
  if(busy)return
  if(verify&&!resend&&code.length!==6){setError('Enter all six digits.');return}
  setBusy(true);setError('');setRequested(false)
  try{
   if(verify||forgot){
    if(!email&&!form.email?.trim())throw Error('Enter your email address.')
    if(verify&&!email){setEmail(form.email.trim());setWait(0)}
    await request('/auth/'+(resend?'resend':mode),'POST',{email:email||form.email.trim(),...(verify&&!resend?{code}:{})})
    if(resend){setWait(60);setDigits(Array(6).fill(''));setRequested(true);return}
    setDone(verify?'Email verified. Sign in to continue.':'If an eligible account exists with this email, check your inbox and spam folder for reset instructions.')
   }else{
    const issue=passwordError(form)
    if(issue)throw Error(issue)
    await request(change?'/me/password':'/auth/reset-password','POST',change?form:{...form,token:reset},change?token:undefined)
    finishPasswordUpdate()
    if(!change) navigate('/login',{replace:true})
   }
  }catch(err){setError((err as Error).message)}finally{setBusy(false)}
 }
 const missing=mode==='reset-password'&&!reset
 return <section className="mx-auto grid w-full max-w-md gap-5 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
 <strong className="text-blue-700">DriveHub · Account security</strong>
 <h1 className="text-3xl font-bold">{verify?'Verify your email':forgot?'Forgot password?':change?'Change password':'Reset password'}</h1>
 {done?<p role="status">{done}</p>:missing?<p role="alert">Invalid reset link.</p>:<form onSubmit={send} className="grid gap-4">
 {(verify||forgot)&&(!email||forgot)&&<label>Registered email<input className={field} type="email" name="email" autoComplete="email" defaultValue={email} required/></label>}
 {verify&&<>{email&&<p>Code for <span className="break-all">{email.replace(/^(.).*@/,'$1•••@')}</span> <button type="button" className="text-blue-700" onClick={()=>{setEmail('');setDigits(Array(6).fill(''));setWait(0);setRequested(false);setError('')}}>Change email</button></p>}
 <fieldset><legend>Six-digit code</legend>
 <div className="mt-2 grid grid-cols-6 gap-2">{Array.from({length:6},(_,i)=>
  <input key={i} aria-label={'Digit '+(i+1)} autoFocus={!!email&&i===0} inputMode="numeric"
    aria-describedby="code-help" autoComplete={i===0?'one-time-code':'off'} className="min-w-0 rounded-lg border border-slate-300 py-3 text-center text-xl focus:outline-blue-600"
    value={digits[i]} onFocus={e=>e.target.select()}
    onChange={e=>{
      const input=e.currentTarget
      const numbers=input.value.replace(/\D/g,'')
      if(numbers.length>=6){setDigits(numbers.slice(0,6).split(''));input.parentElement?.querySelectorAll('input')[5].focus();return}
      const next=[...digits]
      next[i]=numbers.slice(-1)
      setDigits(next)
      if(numbers)input.parentElement?.querySelectorAll('input')[Math.min(i+1,5)].focus()
    }}
    onPaste={e=>{
      e.preventDefault()
      const values=e.clipboardData.getData('text').replace(/\D/g,'').slice(0,6)
      if(!values)return
      const start=values.length===6?0:i
      setDigits(digits.map((d,k)=>values[k-start]??d))
      e.currentTarget.parentElement?.querySelectorAll('input')[Math.min(start+values.length,5)].focus()
    }}
    onKeyDown={e=>{
      const inputs=e.currentTarget.parentElement?.querySelectorAll('input')
      if(e.key==='Backspace'){
        e.preventDefault()
        const index=digits[i]?i:Math.max(0,i-1)
        setDigits(digits.map((d,k)=>k===index?'':d))
        inputs?.[index].focus()
      }else if(e.key==='ArrowLeft'||e.key==='ArrowRight'){
        e.preventDefault()
        inputs?.[i+(e.key==='ArrowLeft'?-1:1)]?.focus()
      }
    }}/>)}</div></fieldset>
 <p id="code-help" className="text-sm text-slate-600">Check your inbox and spam folder. Use the latest code within 10 minutes. If it hasn’t arrived, request another when the timer ends.</p>
 {requested&&<p role="status" className="text-sm text-blue-800">Resend requested. If the address is awaiting verification, check for a new email.</p>}</>}
 {!verify&&!forgot&&<PasswordFields change={change}/>}
 {error&&<p role="alert" className="text-red-700">{error}</p>}
 <Button type="submit" disabled={busy||verify&&code.length!==6}>{busy?'Please wait…':verify?'Verify email':forgot?'Send Reset Link':change?'Update Password':'Reset Password'}</Button>
 {verify&&<button id="resend" formNoValidate disabled={busy||!!wait} className="text-blue-700 disabled:text-slate-500">{wait?'Request another code in '+wait+'s':'Send a new code'}</button>}
 </form>}
 {mode==='reset-password'&&!done&&<Link className="text-blue-700" to="/forgot-password">Request another reset link</Link>}
 <Link className="text-blue-700" to="/login">Return to login</Link></section>
}
