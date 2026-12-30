import Banking, { sections } from './Banking'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Landmark, RefreshCw } from 'lucide-react'
import { api, useSession } from './session'

const pages = {
  customer: ['My accounts', 'customer/accounts'],
  employee: ['Review requests', 'employee/reviews'],
  admin: ['Account management', 'admin/accounts'],
}
const card = 'rounded-2xl bg-white shadow-sm border border-slate-200 p-6 space-y-4 min-w-0'
const button = 'rounded-lg bg-emerald-700 hover:bg-emerald-800 text-white font-semibold px-4 py-2 cursor-pointer disabled:opacity-50 disabled:cursor-default'
const secondary = 'rounded-lg border border-slate-300 px-4 py-2 font-semibold hover:bg-slate-100 cursor-pointer disabled:opacity-50'
const labels = {fullName:'Full name', birthDate:'Date of birth', phone:'Phone number', address:'Address'}

function ProfileForm({ profile, submit }) {
  return <form className={card} onSubmit={event => {
    event.preventDefault()
    submit('customer/profile', Object.fromEntries(new FormData(event.currentTarget)))
  }}>
    <h2 className="text-xl font-bold">Customer profile</h2>
    <p>{profile ? 'Profile rejected. Check the details and submit again.' : 'Submit your profile for employee verification before requesting an account.'} Use fictional details only.</p>
    {Object.entries(labels).map(([name,label]) => <label className="block font-medium" key={name}>{label}
      <input className="block w-full border border-slate-300 rounded-lg p-3 mt-1 font-normal" required name={name}
        type={name==='birthDate'?'date':name==='phone'?'tel':'text'}
        pattern={name==='phone'?'[+]?[0-9]{7,15}':undefined}
        placeholder={name==='phone'?'7 to 15 digits':undefined}
        maxLength={name==='address'?250:name==='phone'?16:100} defaultValue={profile?.[name]}/>
    </label>)}
    <button className={button}>Submit for review</button>
  </form>
}

function Decisions({ path, submit }) {
  return <div className="flex flex-wrap gap-3">
    <button className={button} onClick={()=>submit(path,{approve:true})}>Approve</button>
    <button className={secondary} onClick={()=>submit(path,{approve:false})}>Reject</button>
  </div>
}

function Badge({status}) {
  const color = ['VERIFIED','ACTIVE'].includes(status) ? 'bg-emerald-50 text-emerald-800' : 'bg-amber-50 text-amber-900'
  return <span className={color+' rounded-full px-3 py-1 text-xs font-bold tracking-wide'}>{status}</span>
}

export default function Dashboard({role}) {
  const {account, logout} = useSession()
  const [tab,setTab] = useState('Overview')
  const [receipt,setReceipt] = useState(null)
  const [title,path] = pages[role]
  const [data,setData] = useState(null)
  const [busy,setBusy] = useState(true)
  const [error,setError] = useState('')
  const [revision,setRevision] = useState(0)
  const refresh = () => { setBusy(true); setRevision(n=>n+1) }
  useEffect(()=>{
    const ctrl = new AbortController()
    setError('')
    Promise.all([path,role+'/banking'].map(url=>api.get(url,{signal:ctrl.signal})))
      .then(([overview,banking])=>setData({...overview.data,...banking.data}))
      .catch(()=>{ if (!ctrl.signal.aborted) setError('Could not load the dashboard. Refresh to try again.') })
      .finally(()=>{ if (!ctrl.signal.aborted) setBusy(false) })
    return ()=>ctrl.abort()
  },[revision,path,role])

  async function submit(url,body) {
    setBusy(true)
    setError('')
    setReceipt(null)
    try {
      const {data} = await api.get('auth/csrf')
      const result = await api.post(url,body,{headers:{'X-CSRF-TOKEN':data.token}})
      if (result.data?.reference) setReceipt(result.data)
      refresh()
      return true
    } catch(e) {
      setError(e.response?.data?.detail || 'Could not confirm the action. Refresh to check its status.')
      setBusy(false)
      return false
    }
  }

  const profile = data?.profiles[0]
  return <main className="max-w-6xl mx-auto px-5 py-7 space-y-7 wrap-anywhere">
    <header className="flex items-center flex-wrap gap-5">
      <strong className="flex items-center gap-2 text-xl mr-auto"><Landmark className="text-emerald-700"/>NexaBank</strong>
      <Link className="text-emerald-800 font-semibold" to="/session">Session</Link>
      <button className={secondary} disabled={busy} onClick={()=>logout().catch(()=>setError('Could not sign out. Try again.'))}>Sign out</button>
    </header>
    <section className="bg-[#10294a] text-white p-7 sm:p-10 rounded-3xl flex flex-wrap items-center gap-5">
      <div className="mr-auto space-y-2 min-w-0">
        <p className="uppercase text-emerald-300 tracking-widest text-xs font-bold">{role} · Simulation</p>
        <h1 className="font-bold text-3xl sm:text-4xl tracking-tight">{tab==='Overview'?title:tab}</h1>
        <p className="text-slate-300">{account.email}</p>
      </div>
      <button disabled={busy} onClick={refresh} className={button+' flex items-center gap-2'}><RefreshCw size={16}/>{busy?'Loading…':'Refresh'}</button>
    </section>
    <nav className="flex gap-2 flex-wrap" aria-label="Dashboard">
      {['Overview',...sections[role]].map(name=><button key={name} className={name===tab?button:secondary}
        disabled={busy} aria-pressed={name===tab} onClick={()=>{setTab(name);setReceipt(null);setError('')}}>{name}</button>)}
    </nav>
    {receipt && <p role="status" className="bg-emerald-100 text-emerald-950 rounded-xl p-4">
      {receipt.type} · INR {receipt.amount} · Reference {receipt.reference}</p>}
    {error && <p role="alert" className="text-red-800 bg-red-50 p-4 rounded-xl">{error}</p>}
    {data && tab!=='Overview' && <fieldset className="min-w-0" disabled={busy}>
      <Banking key={tab} {...{role,tab,data,submit,account}}/>
    </fieldset>}
    {data && tab==='Overview' && <fieldset disabled={busy} className="grid gap-6 md:grid-cols-2 items-start min-w-0">
      {role==='customer' && (!profile || profile.status==='REJECTED' ?
        <ProfileForm profile={profile} submit={submit}/> :
        <section className={card}>
          <Badge status={profile.status}/>
          <h2 className="font-bold text-xl">{profile.fullName}</h2>
          {profile.status==='PENDING' ? <p>Your profile is awaiting review. Refresh after an employee verifies it.</p> :
            <><p>Request a new account. Each request needs employee approval.</p>
            <div className="flex gap-3 flex-wrap">{['SAVINGS','CURRENT'].map(type=>
              <button className={button} key={type} disabled={data.accounts.some(a=>a.type===type && a.status==='PENDING')}
                onClick={()=>submit(path,{type})}>Request {type.toLowerCase()}</button>)}</div></>}
        </section>)}
      {role==='employee' && data.profiles.map(p=><section key={p.id} className={card}>
        <h2 className="font-bold text-xl">Profile verification</h2>
        {Object.entries(labels).map(([key,label])=><p key={key}><span className="text-slate-500 block text-sm">{label}</span>{p[key]}</p>)}
        <Decisions path={'employee/profiles/'+p.id+'/review'} submit={submit}/>
      </section>)}
      {data.accounts.map(a=><section key={a.id} className={card}>
        <Badge status={a.status}/>
        <h2 className="font-bold text-xl capitalize">{a.type.toLowerCase()} account</h2>
        {role!=='customer' && <p>{a.fullName}</p>}
        {a.number ? <><p className="tracking-widest font-mono">{a.number}</p>
          <p className="text-2xl font-semibold">{a.currency} {a.balance}</p></> :
          <p>Requested {new Date(a.createdAt).toLocaleString()}</p>}
        {role==='employee' && <Decisions path={'employee/accounts/'+a.id+'/review'} submit={submit}/>}
        {role==='admin' && <button className={secondary} onClick={()=>submit('admin/accounts/'+a.id+'/status',
          {status:a.status==='ACTIVE'?'SUSPENDED':'ACTIVE',version:a.version})}>{a.status==='ACTIVE'?'Suspend':'Reactivate'} account</button>}
      </section>)}
      {!data.accounts.length && !data.profiles.length && role!=='customer' &&
        <p className={card}>{role==='employee'?'All requests have been reviewed.':'No accounts have been opened yet.'}</p>}
    </fieldset>}
  </main>
}
