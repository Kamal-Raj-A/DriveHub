import { PasswordFields,passwordError } from './Security'
import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate } from 'react-router'
import { useMutation } from '@tanstack/react-query'
import { Button } from '@/components/ui/button'
import { home, request, type Session } from './api'
import { useAuth } from './context'

type Mode = 'login' | 'customer' | 'vendor'
const fieldStyle = 'mt-1 w-full rounded-lg border border-border bg-white px-3 py-2.5 focus:outline-primary'
export function AuthPage({ mode }: { mode: Mode }) {
  const auth = useAuth()
  const navigate = useNavigate()
  const [validation, setValidation] = useState('')
  const register = mode !== 'login'
  const submit = useMutation({
    mutationFn: async (form: Record<string, string>) => {
      if(register){
        await request(mode==='vendor'?'/auth/register/vendor':'/auth/register','POST',form)
        navigate('/verify',{state:{email:form.email,sent:true}})
        return
      }
      return request<Session>('/auth/login','POST',form)
    },
    gcTime: 0,
    onSettled: (): void => { submit.reset() },
    onSuccess: session => { if(!session)return; auth.begin(session); navigate(home(session.user), { replace: true }) },
    onError: error => setValidation(error.message),
  })
  if (auth.user) return <Navigate replace to={home(auth.user)} />
  function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = Object.fromEntries(new FormData(event.currentTarget)) as Record<string, string>
    form.email = form.email.trim()
    if(register && passwordError(form)){setValidation(passwordError(form));return}
    delete form.confirm
    setValidation('')
    submit.mutate(form)
  }
  return <section className="mx-auto w-full max-w-md rounded-2xl border border-border bg-white p-6 shadow-sm sm:p-9">
    <h1 className="mb-5 text-3xl font-semibold tracking-tight">{mode === 'login' ? 'Sign in' : mode === 'vendor' ? 'Register your business' : 'Create a customer account'}</h1>
    {mode === 'login' && auth.passwordUpdated&&<p className="mb-4 text-emerald-800" role="status">Password updated. Sign in with your new password.</p>}
    <form onSubmit={send} className="grid gap-4">
      {register && <label>Display name<input name="displayName" autoComplete="name" className={fieldStyle} maxLength={120} required /></label>}
      {mode === 'vendor' && <><label>Business name<input name="businessName" autoComplete="organization" className={fieldStyle} maxLength={160} required /></label>
        <label>City<input name="city" autoComplete="address-level2" className={fieldStyle} maxLength={100} required /></label></>}
      <label>Email<input name="email" type="email" className={fieldStyle} maxLength={254} autoComplete="email" required /></label>
      {register?<PasswordFields/>:<><label>Password<input name="password" type="password" className={fieldStyle} autoComplete="current-password" required /></label>
      <div className="flex flex-wrap justify-between text-sm text-blue-700"><Link to="/forgot-password">Forgot password?</Link><Link to="/verify">Verify email</Link></div></>}
      {validation && <p role="alert" className="text-sm text-red-700">{validation}</p>}
      <Button type="submit" disabled={submit.isPending}>{submit.isPending ? 'Submitting…' : register ? 'Create account' : 'Sign in'}</Button>
    </form>
    <nav aria-label="Account options" className="mt-5 flex flex-wrap gap-4 text-sm text-primary underline">
      {register && <Link to="/login">Sign in</Link>}
      {mode !== 'customer' && <Link to="/register">Customer registration</Link>}
      {mode !== 'vendor' && <Link to="/register/vendor">Vendor registration</Link>}
    </nav>
  </section>
}
