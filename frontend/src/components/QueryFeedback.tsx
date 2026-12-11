import { Button } from '@/components/ui/button'

export function ErrorText({error}: {error: Error}) {
  return <p role="alert" className="rounded-lg bg-red-50 p-3 text-red-800">{error.message}</p>
}

export function Pagination({page,size,total,go}: {page:number;size:number;total:number;go:(page:number)=>void}) {
  return <div className="flex items-center gap-3">
    <Button variant="outline" disabled={page===0} onClick={()=>go(page-1)}>Previous</Button>
    <span>Page {page+1}</span>
    <Button variant="outline" disabled={(page+1)*size>=total} onClick={()=>go(page+1)}>Next</Button>
  </div>
}
