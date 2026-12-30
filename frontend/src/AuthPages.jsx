import { useEffect, useState } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { ArrowRight, ArrowLeft, Eye, EyeOff, Landmark, LockKeyhole, Mail, ShieldCheck, LogOut, CheckCircle2 } from 'lucide-react'
import { api, postAuth, useSession } from './session'
import BankArt from './BankArt'

const screens = {
  login: ['Welcome back', 'Sign in to your NexaBank account.', 'Sign in'],
  register: ['Create your account', 'Use a fictional email address for this simulation.', 'Create account'],
  'forgot-password': ['Forgot password?', 'Request a password reset link in the local mail sandbox.', 'Send reset link'],
  'reset-password': ['Set a new password', 'Choose a password you haven’t used before.', 'Reset password'],
  'verify-email': ['Verify your email', 'Confirm the address you registered with NexaBank.', 'Verify email'],
  'resend-verification': ['Request a new link', 'Enter your registration email to request a new verification link.', 'Resend verification'],
}
const messages = {
  register: 'If this address is new, open the verification link in the local mail sandbox.',
  'forgot-password': 'If this account is eligible, a reset link will appear in the local mail sandbox.',
  'reset-password': 'Your password was updated. Sign in with your new password.',
  'resend-verification': 'If verification is pending, check the local mail sandbox for your new link.',
  'verify-email': 'Your email is verified. You can now sign in.',
}

function Layout({ children }) {
  return <main className="access">
    <aside className="brand-panel">
      <Link className="brand" to="/"><Landmark size={29} aria-hidden />NexaBank</Link>
      <div className="pitch">
        <p className="eyebrow">Digital banking simulator</p>
        <h2>Explore banking<br/>with <span>simulated funds.</span></h2>
        <BankArt />
      </div>
      <Link className="status-link" to="/status"><ShieldCheck size={18} aria-hidden/> System status</Link>
    </aside>
    <section className="auth-surface"><div className="auth-content">{children}</div></section>
  </main>
}

function Field({ label, name, type, value, change, autoComplete, extra }) {
  const [show, toggle] = useState(false)
  const secret = type === 'password'
  const Icon = type === 'email' ? Mail : LockKeyhole
  const Visibility = show ? EyeOff : Eye
  return <div className="field">
    <div className="field-title"><label htmlFor={name}>{label}</label>{extra}</div>
    <div className="field-box">
      <Icon size={19} aria-hidden/>
      <input required id={name} name={name} type={show ? 'text' : type} value={value}
        autoComplete={autoComplete} maxLength={name === 'email' ? 254 : 72}
        placeholder={name === 'email' ? 'you@example.test' : name === 'token' ? 'Paste the code from your link' : 'Enter your password'}
        onChange={event => change(event.target.value)} />
      {secret && <button type="button" aria-label={show ? 'Hide password' : 'Show password'} onClick={() => toggle(!show)}><Visibility size={19}/></button>}
    </div>
  </div>
}

export function AuthPage({ page }) {
  const [title, description, action] = screens[page]
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [proof, setProof] = useState(() => window.location.hash.slice(1))
  const [error, setError] = useState('')
  const [sent, setSent] = useState(false)
  const [busy, setBusy] = useState(false)
  const { account, loading, login } = useSession()
  const navigate = useNavigate()
  const location = useLocation()
  const isLogin = page === 'login'
  const needsProof = ['verify-email','reset-password'].includes(page)
  const newPassword = ['register','reset-password'].includes(page)
  const requirements = [password.length >= 12, /\p{Lu}/u.test(password), /\p{Ll}/u.test(password), /\p{Nd}/u.test(password), /[^\p{L}\p{N}]/u.test(password)]
  const strong = requirements.every(Boolean) && new TextEncoder().encode(password).length <= 72

  useEffect(() => {
    document.title = title + ' · NexaBank'
    if (needsProof && window.location.hash) history.replaceState(history.state, '', location.pathname)
  }, [title, needsProof, location.pathname])

  async function submit(event) {
    event.preventDefault()
    setError('')
    if (newPassword && !strong) return setError('Meet all password requirements and stay within 72 UTF-8 bytes.')
    if (needsProof && !/^[A-Za-z0-9_-]{43}$/.test(proof)) return setError('Use the complete code from your latest link.')
    setBusy(true)
    try {
      const body = needsProof ? { token: proof } : { email: email.trim() }
      if (newPassword || isLogin) body.password = password
      if (isLogin) {
        await login(body)
        navigate('/session', { replace: true })
      } else {
        await postAuth(page, body)
        setPassword('')
        setProof('')
        setSent(true)
      }
    } catch (e) {
      setError(e.response?.data?.detail || 'Unable to reach NexaBank. Check system status and try again.')
    } finally { setBusy(false) }
  }

  if (isLogin && account) return <Navigate to="/session" replace/>
  return <Layout>
    {sent ? <div role="status"><CheckCircle2 className="text-emerald-700 mb-5" size={40}/>
      <h1>{needsProof ? 'All set' : 'Check your inbox'}</h1><p>{messages[page]}</p>
    </div> : <>
      <h1>{title}</h1><p>{description}</p>
      {isLogin && location.state?.expired && <p role="status">Your session ended. Sign in again.</p>}
      <form onSubmit={submit}>
        {needsProof ? <Field label="One-time code" name="token" type="password" value={proof} change={setProof} autoComplete="one-time-code" />
          : <Field label="Email address" name="email" type="email" value={email} change={setEmail} autoComplete="username" />}
        {(newPassword || isLogin) && <Field name="password" type="password" label={newPassword ? 'New password' : 'Password'}
          value={password} change={setPassword} autoComplete={newPassword ? 'new-password' : 'current-password'}
          extra={isLogin && <Link to="/forgot-password">Forgot password?</Link>} />}
        {newPassword && <div className="strength">
          <div className="flex gap-1 mb-2" aria-hidden>{requirements.map((_,i) =>
            <span className={i < requirements.filter(Boolean).length ? 'bg-emerald-600' : 'bg-slate-200'} key={i}/>)}</div>
          <span aria-live="polite">{strong ? 'All requirements met.' : 'Use 12+ characters with uppercase, lowercase, a number and a symbol.'}</span>
        </div>}
        {error && <p role="alert">{error}</p>}
        <button className="primary" disabled={busy || loading}>{busy ? 'Please wait…' : action} <ArrowRight size={19} aria-hidden/></button>
      </form>
    </>}
    {isLogin ? <>
      <div className="join">New to NexaBank? <Link to="/register">Create account</Link></div>
      <div className="resend"><Link to="/resend-verification">Resend verification email</Link></div>
    </> : <div className="back"><Link to="/login"><ArrowLeft size={16}/> Back to sign in</Link>
      {needsProof && !sent && <Link to={page === 'verify-email' ? '/resend-verification' : '/forgot-password'}>Request new link</Link>}</div>}
  </Layout>
}

export function SessionPage({ role }) {
  const { account, logout } = useSession()
  const [identity, setIdentity] = useState(null)
  const [error, setError] = useState('')
  const navigate = useNavigate()
  useEffect(() => {
    const ctrl = new AbortController()
    api.get((role || 'auth') + '/me', { signal: ctrl.signal }).then(r => setIdentity(r.data))
      .catch(e => { if (!ctrl.signal.aborted) {
        if (e.response?.status === 403) navigate('/unauthorized')
        else setError('Could not load session details.')
      } })
    return () => ctrl.abort()
  }, [role, navigate])
  async function leave() {
    try {
      await logout()
      navigate('/login', {replace:true})
    } catch { setError('Could not confirm logout. Please retry.') }
  }
  return <Layout>
    <h1>{role ? role[0].toUpperCase()+role.slice(1)+' access' : 'Your session'}</h1>
    <p>{identity?.email || 'Checking access…'}</p>
    <nav className="my-6">{role ? <Link to="/session">Session overview</Link> :
      account.roles.map(r => <Link className="block" key={r} to={'/'+r.slice(5).toLowerCase()}>Open {r.slice(5).toLowerCase()} dashboard →</Link>)}</nav>
    {error && <p role="alert">{error}</p>}
    <button className="primary" onClick={leave}><LogOut size={18}/> Sign out</button>
  </Layout>
}

export function Unauthorized() {
  return <Layout><h1>Access denied</h1><p>Your role doesn’t have permission to open this page.</p>
    <Link to="/session">Return to your session</Link></Layout>
}
