import { createContext, useContext, useEffect, useState } from 'react'
import axios from 'axios'
import { Navigate } from 'react-router-dom'

const transport = axios.create({ baseURL: '/api/v1/auth', timeout: 15000 })
export const api = axios.create({ baseURL: '/api/v1', timeout: 15000 })
const Session = createContext(null)
export const useSession = () => useContext(Session)
let access = null
let user = null
let refreshTask
let timer
let generation = 0
const subscribers = new Set()
const channel = typeof BroadcastChannel === 'function' ? new BroadcastChannel('nexa-session') : null

function update(grant) {
  clearTimeout(timer)
  access = grant?.accessToken ?? null
  user = grant?.user ?? null
  for (const notify of subscribers) notify(user)
  if (access) timer = setTimeout(() => refresh().catch(() => {}), (grant.expiresIn - 45) * 1000)
}

function clear() {
  generation++
  update(null)
}

if (channel) channel.onmessage = clear

// Serialise cookie changes across same-origin tabs where Web Locks is available.
const exclusive = fn => navigator.locks ? navigator.locks.request('nexa-auth', fn) : fn()

async function submit(path, body) {
  const csrf = await transport.get('csrf')
  return (await transport.post(path, body, { headers: { 'X-CSRF-TOKEN': csrf.data.token } })).data
}

export const postAuth = (path, body) => exclusive(() => submit(path, body))

function refresh() {
  if (!refreshTask) {
    const epoch = generation
    refreshTask = exclusive(async () => {
      if (epoch !== generation) return
      try {
        const data = await submit('refresh', {})
        if (epoch === generation) update(data)
      } catch (error) {
        if (epoch === generation) clear()
        throw error
      }
    }).finally(() => { refreshTask = null })
  }
  return refreshTask
}

api.interceptors.request.use(config => {
  if (access) config.headers.Authorization = 'Bearer ' + access
  config.epoch = generation
  return config
})
api.interceptors.response.use(response => response, async error => {
  const config = error.config
  if (error.response?.status !== 401 || config.retried || generation !== config.epoch || !access) throw error
  config.retried = true
  if (config.headers.Authorization === 'Bearer ' + access) await refresh()
  if (!access || generation !== config.epoch) throw error
  return api.request(config)
})

async function login(body) {
  await exclusive(async () => {
    const grant = await submit('login', body)
    generation++
    update(grant)
    channel?.postMessage('changed')
  })
}

async function logout() {
  await exclusive(async () => {
    await submit('logout', {})
    clear()
    channel?.postMessage('logout')
  })
}

export function SessionProvider({ children }) {
  const [account, setAccount] = useState(user)
  const [loading, setLoading] = useState(true)
  useEffect(() => {
    subscribers.add(setAccount)
    refresh().catch(() => {}).finally(() => setLoading(false))
    return () => subscribers.delete(setAccount)
  }, [])
  return <Session.Provider value={{ account, login, logout, loading }}>{children}</Session.Provider>
}

export function Protected({ role, children }) {
  const { account, loading } = useSession()
  if (loading) return <p role="status">Checking your session…</p>
  if (!account) return <Navigate replace to="/login" state={{ expired: true }} />
  if (role && !account.roles.includes('ROLE_' + role.toUpperCase())) return <Navigate replace to="/unauthorized" />
  return children
}
