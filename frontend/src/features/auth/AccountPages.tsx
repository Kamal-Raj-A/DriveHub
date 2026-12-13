import { lazy, Suspense } from 'react'
import { Link, Navigate, Outlet } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Button } from '@/components/ui/button'
import { useAuth } from './context'
import { home, request, type Application, type Role } from './api'

const Customer=lazy(()=>import('./Insights').then(m=>({default:m.Customer})))
const Insights=lazy(()=>import('./Insights').then(m=>({default:m.Insights})))
export function Protected({ role, pending }: { role?: Role; pending?: boolean }) {
  const auth = useAuth()
  if (auth.loading) return <p role="status">Loading profile…</p>
  if (auth.failed) return <Button onClick={auth.refresh}>Retry profile</Button>
  if (!auth.user) return <Navigate to="/login" replace />
  if (pending && auth.user.vendorApplicationStatus !== 'PENDING') return <Navigate to={home(auth.user)} replace />
  if (role && !auth.user.roles.includes(role)) return <Navigate to="/unauthorized" replace />
  return <Outlet />
}
export function Dashboard({ title }: { title: string }) {
  const { user, refresh } = useAuth()
  return <section className="rounded-2xl border border-border bg-white p-7 sm:p-10">
    <h1 className="text-3xl font-semibold">{title}</h1>
    <p className="mt-3">{user?.displayName} · {user?.email}</p>
    {user?.vendorApplicationStatus && <p className="mt-4">Vendor application: {user.vendorApplicationStatus.toLowerCase()}</p>}
    {title === 'Vendor approval pending' && <Button className="mt-4" onClick={refresh}>Check approval</Button>}
    <Suspense fallback={<p>Loading dashboard…</p>}>
      {title==='Customer dashboard'&&<Customer/>}
      {title==='Vendor dashboard'&&<Insights area="vendor"/>}
      {title==='Admin dashboard'&&<><ApprovalQueue/><Insights area="admin"/></>}
    </Suspense>
  </section>
}
function ApprovalQueue() {
  const { token } = useAuth()
  const cache = useQueryClient()
  const queue = useQuery({ queryKey: ['pending-applications'], queryFn: () => request<Application[]>('/admin/vendor-applications','GET',undefined,token) })
  const decide = useMutation({
    mutationFn: ({ id, decision }: { id: string; decision: string }) => request('/admin/vendors/' + id + '/decision','PUT',
      { decision, reason: 'Development admin reviewed the application' },token),
    onSuccess: () => cache.invalidateQueries({ queryKey: ['pending-applications'] }),
  })
  return <section className="mt-8"><h2 className="mb-3 text-xl font-semibold">Pending vendor applications</h2>
    {queue.isPending && <p>Loading applications…</p>}
    {(queue.error || decide.error) && <p role="alert">Application review is unavailable. Refresh and try again.</p>}
    {queue.data?.length === 0 && <p>No applications awaiting review.</p>}
    {queue.data?.map(v => <article key={v.id} className="flex flex-wrap items-center gap-3 border-t border-border py-3">
      <span className="mr-auto">{v.businessName} · {v.city}</span>
      {['APPROVED','REJECTED'].map(d => <Button key={d} variant="outline" disabled={decide.isPending}
        onClick={() => decide.mutate({ id:v.id,decision:d })}>{d === 'APPROVED' ? 'Approve' : 'Reject'}</Button>)}
    </article>)}
  </section>
}
export function Unauthorized() {
  const { user } = useAuth()
  return <section><h1 className="text-3xl font-semibold">Access denied</h1><p className="mt-3">Your account cannot access this page.</p>
    <Link className="text-primary underline" to={user ? home(user) : '/login'}>Return to your account</Link></section>
}
