// Run only on a fresh demo. Creates synthetic records and leaves them for inspection.
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'

const origin = 'http://127.0.0.1:18080'
const inbox = 'http://127.0.0.1:18025/api/v1/'
const password = execFileSync('docker', ['compose','-f','compose.demo.yml','run','--rm','--no-deps','-T','init','password'], { encoding:'utf8' }).trim().split(/\r?\n/).at(-1)
const login = async (email, password) => (await api('/auth/login', null, {email,password})).accessToken
async function api(path, token, data, method = data ? 'POST' : 'GET') {
  const headers = {'Content-Type':'application/json', 'Idempotency-Key':randomUUID()}
  if (token) headers.Authorization = 'Bearer ' + token
  const response = await fetch(origin+'/api/v1'+path, {method,headers,body:JSON.stringify(data),redirect:'error'})
  if (!response.ok) throw Error(method+' '+path+' '+response.status)
  const text = await response.text()
  return text ? JSON.parse(text) : null
}

const email = randomUUID()+'@example.invalid'
async function message(pattern) {
  for (let attempt=0; attempt<30; attempt++) {
    const {messages} = await (await fetch(inbox+'messages')).json()
    for (const mail of messages.filter(m=>m.To.some(t=>t.Address===email))) {
      const {Text} = await (await fetch(inbox+'message/'+mail.ID)).json()
      const match = Text.match(pattern)
      if (match) return match[1]
    }
    await new Promise(resolve=>setTimeout(resolve,500))
  }
  throw Error('Mailpit timeout')
}

assert.equal((await api('/health')).status,'UP')
assert.equal((await api('/checkout')).available,false)
assert.ok((await (await fetch(origin)).text()).includes('DriveHub'))
const customer = await login('customer@example.invalid', password)
for (const role of ['vendor','admin']) {
  const token = await login(role+'@example.invalid', password)
  assert.ok(await api('/'+role+'/dashboard',token))
}
console.log('Health, web, disabled checkout, three logins and analytics passed')
const cars = await api('/cars')
assert.equal(cars.totalElements,5)
const services = await api('/services')
assert.equal(services.totalElements,3)
const slots = await api('/service-slots?serviceId='+services.items[0].id)
const day = n=>new Date(Date.now()+n*86400000).toISOString().slice(0,10)
for (const [type,input] of [
  ['rentals',{carId:cars.items[0].id,startDate:day(4),endDate:day(6)}],
  ['services',{slotId:slots.items[0].id}]
]) {
  const hold = await api('/me/bookings/'+type,customer,input)
  assert.equal(hold.status,'PENDING')
  const cancelled = await api('/me/bookings/'+hold.id+'/cancellation',customer,undefined,'PUT')
  assert.equal(cancelled.status,'CANCELLED')
}
assert.ok((await api('/me/notifications',customer)).items.length)
console.log('Catalog, appointments, both holds, cancellations and notifications passed')
await api('/auth/register',null,{displayName:'Demo Visitor',email,password:randomUUID()})
const code = await message(/\b(\d{6})\b/)
await api('/auth/verify',null,{email,code})
await api('/auth/forgot-password',null,{email})
const token = await message(/reset-password#([\w-]+)/)
const next = randomUUID()
await api('/auth/reset-password',null,{token,password:next,confirm:next})
assert.ok(await login(email,next))
console.log('Mailpit OTP, verification and password recovery passed')
await api('/me/bookings/1/review',customer,{rating:5,text:'Smooth station pickup.'})
console.log('Review submitted')
