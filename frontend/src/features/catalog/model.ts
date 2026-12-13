export const types = ['HATCHBACK','SEDAN','SUV','MUV','COUPE','CONVERTIBLE','VAN','PICKUP']
export const fuels = ['PETROL','DIESEL','ELECTRIC','HYBRID','CNG']
export const transmissions = ['MANUAL','AUTOMATIC']
export type Car = {
  id: string; vendor: string; make: string; model: string; year: number | null; vehicleType: string | null
  fuel: string | null; transmission: string; seats: number; city: string; pickupLocation: string | null
  dailyPrice: number; dailyRateMinor: number; description: string | null; imageUrls: string[]
}
export type Listing = { car: Car; registration: string; approvalStatus: string; active: boolean; decisionReason: string | null }
export type Page<T> = { items: T[]; page: number; size: number; totalElements: number }
export type Preview = { available: boolean; quoteMinor: number | null; unitPriceMinor:number; quantity:number }
export type Day = { date: string; status: string }
export const money = (amount: number) => new Intl.NumberFormat('en-IN',{ style:'currency',currency:'INR',maximumFractionDigits:2 }).format(amount)
export const field = 'w-full rounded-lg border border-slate-300 bg-white px-3 py-2.5 text-slate-900 focus-visible:outline-2 focus-visible:outline-blue-600'
export const panel = 'rounded-2xl border border-slate-200 bg-white p-5 shadow-[0_4px_20px_#10204006] sm:p-6'
export const link = 'rounded-lg bg-blue-700 px-4 py-2 font-semibold text-white hover:bg-blue-800'
export function range(params: FormData) {
  return new URLSearchParams({startDate:String(params.get('startDate')),endDate:String(params.get('endDate'))}).toString()
}
