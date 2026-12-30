import Dashboard from "./Dashboard"
import { StrictMode, useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import { ArrowUpRight, CheckCircle2, CircleAlert, Database, Landmark, LoaderCircle, RefreshCw, Server, ShieldCheck } from 'lucide-react'
import axios from 'axios'
import './styles.css'
import { AuthPage, SessionPage, Unauthorized } from './AuthPages'
import { Protected, SessionProvider } from './session'

const states = {
  checking: [LoaderCircle, 'Checking connection', 'Waiting for a response from the banking service.'],
  ready: [CheckCircle2, 'System ready', 'The banking service can reach PostgreSQL.'],
  offline: [CircleAlert, 'Service unavailable', 'Start the backend and database, then check again.'],
}

function Readiness() {
  const [status, setStatus] = useState('checking')
  const [attempt, setAttempt] = useState(0)
  const [Icon, title, message] = states[status]

  useEffect(() => {
    const controller = new AbortController()
    axios.get('/actuator/health/readiness', { signal: controller.signal, timeout: 7000 })
      .then(({ data }) => setStatus(data.status === 'UP' ? 'ready' : 'offline'))
      .catch(() => { if (!controller.signal.aborted) setStatus('offline') })
    return () => controller.abort()
  }, [attempt])

  return <section id="status" className="rounded-3xl bg-white p-7 sm:p-10 shadow-xl shadow-slate-200/60 border border-slate-200">
    <div className="flex justify-between items-center mb-10">
      <h2 className="text-lg font-semibold">System status</h2>
      <Server aria-hidden className="text-slate-400" />
    </div>
    <div role="status" className="min-h-46">
      <Icon size={38} className={status === 'offline' ? 'text-amber-600' : 'text-emerald-600'} aria-hidden />
      <h3 className="text-2xl font-semibold mt-4 tracking-tight">{title}</h3>
      <p className="text-slate-600 mt-2">{message}</p>
    </div>
    <button disabled={status === 'checking'} onClick={() => {
      setStatus('checking')
      setAttempt(n => n + 1)
    }} className="bg-[#10294a] text-white rounded-xl flex gap-3 items-center justify-center p-4 w-full font-semibold enabled:hover:bg-[#194573] enabled:cursor-pointer disabled:opacity-60">
      <RefreshCw size={18} aria-hidden /> Check connection
    </button>
  </section>
}

function Home() {
  return <div className="max-w-6xl mx-auto px-6 sm:px-10">
    <header className="flex justify-between items-center py-7">
      <div className="flex items-center gap-2 text-2xl font-bold tracking-tight">
        <Landmark className="text-emerald-700" aria-hidden /> NexaBank
      </div>
      <a href="/login" className="flex items-center gap-1 text-sm font-semibold">Sign in <ArrowUpRight size={16} aria-hidden /></a>
    </header>
    <main className="grid lg:grid-cols-[1.45fr_1fr] gap-6 my-8 lg:my-20">
      <section className="relative isolate overflow-hidden rounded-3xl bg-[#10294a] text-white p-8 sm:p-12">
        <svg aria-hidden="true" className="absolute -right-32 -bottom-44 -z-10" width="480" height="480">
          {Array.from({length: 22}, (_, i) => <circle key={i} cx="240" cy="240" r={67 + i * 8} stroke="#42e7bf" opacity=".3" fill="none" />)}
        </svg>
        <p className="uppercase text-xs font-bold tracking-[.18em] text-emerald-300 flex gap-2 items-center"><ShieldCheck size={19} aria-hidden /> Banking simulation</p>
        <h1 className="my-8 text-4xl sm:text-6xl font-semibold tracking-tight">Digital banking.<br/><span className="text-emerald-300">Simulated funds.</span></h1>
        <p className="max-w-sm leading-7 text-slate-200">This local environment checks the connection between the web app, banking service and database. No real accounts or money are involved.</p>
      </section>
      <Readiness />
    </main>
    <footer className="border-t border-slate-200 py-6 text-sm text-slate-600 flex gap-2 items-center"><Database size={16} aria-hidden /> Development environment</footer>
  </div>
}

createRoot(document.getElementById('root')).render(
  <StrictMode><BrowserRouter><SessionProvider><Routes>
    <Route path="/" element={<Navigate replace to="/login" />} />
    <Route path="/status" element={<Home />} />
    {['login','register','verify-email','resend-verification','forgot-password','reset-password'].map(page =>
      <Route key={page} path={'/'+page} element={<AuthPage key={page} page={page}/>} />)}
    <Route path="/unauthorized" element={<Unauthorized />} />
    <Route path="/session" element={<Protected><SessionPage /></Protected>} />
    {['customer','employee','admin'].map(role =>
      <Route key={role} path={'/'+role} element={<Protected role={role}><Dashboard key={role} role={role}/></Protected>} />)}
    <Route path="*" element={<Navigate to="/" replace />} />
  </Routes></SessionProvider></BrowserRouter></StrictMode>
)
