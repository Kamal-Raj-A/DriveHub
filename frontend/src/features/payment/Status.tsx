import { useQuery } from '@tanstack/react-query'
import {request} from '../auth/api'
export function useCheckout(){
 return useQuery({queryKey:['checkout-status'],queryFn:()=>request<{available:boolean}>('/checkout'),staleTime:30000,retry:1})
}
export function DemoNotice(){
 const q=useCheckout()
 return <aside role="status" className="rounded-xl bg-blue-50 p-3 text-sm text-blue-950">
 <strong>Demo Payment — No real money will be charged.</strong> Please use test payment details only.
 {q.isPending?' Checking checkout…':!q.data?.available||q.error?' Test checkout is unavailable. Please try again later.':
 <p className="mt-1">Test UPI if available · success@razorpay or failure@razorpay. Or use <a className="underline" target="_blank" rel="noreferrer" href="https://razorpay.com/docs/payments/payments/test-card-details/">Razorpay test cards</a>. Never enter real payment credentials.</p>}
 </aside>
}
