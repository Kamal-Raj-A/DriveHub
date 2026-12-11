import { useQuery } from '@tanstack/react-query'
import { RefreshCw } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { getApiHealth } from '@/lib/api'

export function ApiStatus() {
  const query = useQuery({
    queryKey: ['api-health'],
    queryFn: ({ signal }) => getApiHealth(signal),
    retry: false,
    refetchInterval: 30_000,
  })
  const label = query.isFetching ? 'Checking API…' : query.isSuccess ? 'API connected' : 'API unavailable'
  return (
    <section aria-label="Development status" className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-border bg-white p-5">
      <div className="flex items-center gap-3" role="status">
        <span aria-hidden="true" className={query.isFetching ? 'h-2 w-2 rounded-full bg-amber-500' : query.isSuccess ? 'h-2 w-2 rounded-full bg-emerald-600' : 'h-2 w-2 rounded-full bg-red-600'} />
        <span className="text-sm font-medium">{label}</span>
      </div>
      <Button variant="outline" disabled={query.isFetching} onClick={() => void query.refetch()}>
        <RefreshCw size={15} aria-hidden="true" /> Check again
      </Button>
    </section>
  )
}
