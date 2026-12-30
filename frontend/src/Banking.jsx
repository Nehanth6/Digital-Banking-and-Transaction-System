import { useState } from 'react'
import { Link } from 'react-router-dom'
import './banking.css'

export const sections = {
  customer:['Transfer','Beneficiaries','Statements','Notifications','Support'],
  employee:['Cash desk','Beneficiaries','Activity','Alerts','Support'],
  admin:['Reports','Activity','Alerts','Users','Limits','Support','Audit'],
}
const time = value => new Date(value).toLocaleString()
const label = key => key.replaceAll('_',' ')
const fields = form => Object.fromEntries(new FormData(form))
const totals = rows => rows.reduce((n,r)=>n+BigInt(r.amount.replace('.','')),0n)
const inr = n => 'INR '+(n/100n).toLocaleString('en-IN')+'.'+String(n%100n).padStart(2,'0')

function Action({path,body={},submit,confirm,children}) {
  return <button type="button" onClick={()=>{
    if (!confirm || window.confirm(confirm)) submit(path,body)
  }}>{children}</button>
}

function Form({path,submit,children,button}) {
  return <form onSubmit={async e=>{
    e.preventDefault()
    const form=e.currentTarget
    if(await submit(path,fields(form))) form.reset()
  }}>{children}<button>{button}</button></form>
}

function Money({role,data,submit}) {
  const customer=role==='customer'
  const active=data.accounts.filter(a=>a.status==='ACTIVE')
  const approved=data.beneficiaries.filter(b=>b.status==='APPROVED')
  const [pending,setPending]=useState(null)
  const limits=data.limits
  async function send(order) {
    setPending(order)
    if(await submit(order.path,order.body)) setPending(null)
  }
  return <div className="bank-grid"><section>
    <h2>{customer?'Send simulated funds':'Record simulated cash'}</h2>
    {pending ? <>
      <p>{pending.summary}</p><p>Check Activity or Statements if the result is unclear. Retrying uses the same request key.</p>
      <button onClick={()=>send(pending)}>Retry request</button>
      <button onClick={()=>setPending(null)}>New request</button>
    </> : customer && (!active.length || !approved.length) ?
      <p>To send money, open an active account and add a beneficiary for employee approval.</p> :
      <form onSubmit={e=>{
        e.preventDefault()
        const {operation,...body}=fields(e.currentTarget)
        const summary=operation+' · INR '+body.amount+' · '+body.account+(body.destination?' → '+body.destination:'')
        if(window.confirm('Confirm simulated '+summary+'?')) send({summary,path:role+'/'+operation,body:{...body,key:crypto.randomUUID()}})
      }}>
        {customer ? <>
          <input type="hidden" name="operation" value="transfers"/>
          <label>From<select name="account">{active.map(a=><option key={a.id} value={a.number}>{a.number} · INR {a.balance}</option>)}</select></label>
          <label>To<select name="destination">{approved.map(b=><option key={b.id} value={b.number}>{b.nickname} · {b.number}</option>)}</select></label>
        </> : <>
          <label>Operation<select name="operation"><option value="deposits">Deposit</option><option value="withdrawals">Withdrawal</option></select></label>
          <label>Account number<input name="account" required pattern="[0-9]{12}" inputMode="numeric"/></label>
        </>}
        <label>Amount (INR)<input required type="number" min="0.01" step="0.01" name="amount" max={limits.per_transaction}/></label>
        <button>{customer?'Review transfer':'Review cash entry'}</button>
      </form>}
  </section><section><h2>Simulation limits</h2>
    {Object.entries(limits).map(([k,v])=><p key={k} className="capitalize">{label(k)} · {k==='daily_count'?'':'INR '}{v}</p>)}
    <small>Daily caps reset at midnight UTC. Transfers and withdrawals share a customer-wide count.</small>
  </section></div>
}

function Statement({data,role,submit}) {
  const [number,setNumber]=useState('')
  const [start,setStart]=useState('')
  const [end,setEnd]=useState('')
  const customer=role==='customer'
  const rows=data.history.filter(r=>{
    const day=new Date(r.created_at).toISOString().slice(0,10)
    return (!number || r.number===number) && (!start || day>=start) && (!end || day<=end)
  })
  function download(){
    const columns=['number','created_at','reference','type','side','amount','balance_after','counterpart','reversed','original']
    const csv=[columns.join(','),...rows.map(r=>columns.map(k=>r[k]??'').join(','))].join('\r\n')
    const link=document.createElement('a')
    link.href=URL.createObjectURL(new Blob([csv],{type:'text/csv'}))
    link.download='NexaBank-simulation.csv'
    link.click()
    setTimeout(()=>URL.revokeObjectURL(link.href),1000)
  }
  return <>
    <section><h2>{customer?'Account statement':'Transaction history'}</h2>
      <div className="bank-grid">
        {customer && <label>Account<select value={number} onChange={e=>setNumber(e.target.value)}>
          <option value="">All accounts</option>{data.accounts.filter(a=>a.number).map(a=><option key={a.id}>{a.number}</option>)}
        </select></label>}
        <label>From (UTC)<input type="date" value={start} onChange={e=>setStart(e.target.value)}/></label>
        <label>Through (UTC)<input type="date" value={end} onChange={e=>setEnd(e.target.value)}/></label>
      </div>
      {customer && <><Chart rows={rows} field="side" categories={['CREDIT','DEBIT']}/>
        <button disabled={!rows.length} onClick={download}>Download CSV</button></>}
    </section>
    {!rows.length && <p>No transactions in this period.</p>}
    {rows.map(r=><section key={r.reference+r.side}>
      <h2>{r.type} {r.side} · INR {r.amount} {r.reversed && '· Reversed'}</h2>
      <p>{customer ? r.number+' · Other party '+r.counterpart+' · Balance INR '+r.balance_after : r.source+' → '+r.destination}</p>
      <small>{time(r.created_at)} · {r.reference}</small>
      {r.original && <p>Reversal of {r.original}</p>}
      {role==='admin' && !r.reversed && !r.original && <Action submit={submit} path="admin/reversals"
        confirm={'Reverse the full INR '+r.amount+' transaction '+r.reference+'?'}
        body={{original:r.reference,key:crypto.randomUUID()}}>Reverse transaction</Action>}
    </section>)}
  </>
}

function Chart({rows,field,categories}) {
  const total=totals(rows)
  return categories.map(k=>{
    const value=totals(rows.filter(r=>r[field]===k))
    return <div key={k}><small>{k} · {inr(value)}</small>
      <progress aria-label={k} max="100" value={total?Number(value*100n/total):0}/></div>
  })
}

function Support({data,role,submit}) {
  return <>
    {role==='customer' && <section><h2>Open a ticket</h2>
      <Form submit={submit} path="customer/tickets" button="Send ticket">
        <label>Subject<input name="subject" required maxLength="100"/></label>
        <label>Message<textarea name="message" required maxLength="1000" placeholder="Use fictional details only"/></label>
      </Form></section>}
    {!data.tickets.length && <p>No support conversations yet.</p>}
    {data.tickets.map(t=><section key={t.id}><h2>{t.subject} · {t.status}</h2>
      <small>{t.email} · {t.assignee||'Unassigned'}</small>
      {data.messages.filter(m=>m.ticket_id===t.id).map((m,i)=><p key={i}><strong>{m.email}</strong> {m.body} · {time(m.created_at)}</p>)}
      {t.status!=='CLOSED' && <>
        <Form submit={submit} path={role+'/tickets/'+t.id+'/reply'} button="Send reply">
          <label>Reply<input name="message" required maxLength="1000"/></label>
        </Form>
        {role!=='customer' && <Action submit={submit} path={role+'/tickets/'+t.id+'/close'}>Close ticket</Action>}
      </>}
    </section>)}
  </>
}

function Panel(props) {
  const {role,tab,data,submit,account}=props
  const customer=role==='customer'
  switch(tab){
    case 'Transfer':
    case 'Cash desk': return <Money {...props}/>
    case 'Statements':
    case 'Activity': return <Statement {...props}/>
    case 'Support': return <Support {...props}/>
    case 'Beneficiaries': return <>
      {customer && <section><h2>Add a beneficiary</h2>
        {data.profiles[0]?.status==='VERIFIED' ?
          <Form path="customer/beneficiaries" submit={submit} button="Request approval">
            <label>Nickname<input required maxLength="50" name="nickname"/></label>
            <label>Destination account<input name="number" required inputMode="numeric" pattern="[0-9]{12}"/></label>
          </Form> : <p>Verify your profile first.</p>}</section>}
      {!data.beneficiaries.length && <p>No beneficiaries to display.</p>}
      {data.beneficiaries.map(b=><section key={b.id}>
        <h2>{b.nickname} · {b.status}</h2>
        <p>{!customer && b.requester+' → '}{b.recipient} · {b.number}</p>
        {(customer?['remove']:['approve','reject']).map(decision=><Action key={decision} submit={submit}
          path={role+'/beneficiaries/'+b.id+'/'+decision}>{decision} beneficiary</Action>)}
      </section>)}
    </>
    case 'Notifications': return <>
      {data.notifications.length ? <Action path="customer/read" submit={submit}>Mark all read</Action> : <p>No notifications yet.</p>}
      {data.notifications.map(n=><section key={n.id}><h2>{!n.read_at && 'New · '}{n.message}</h2>
        <small>{time(n.created_at)} · {n.reference}</small></section>)}
    </>
    case 'Alerts': return <>
      {!data.alerts.length && <p>No transactions have triggered the simulation rule.</p>}
      {data.alerts.map(a=><section key={a.id}><h2>{a.status} · {a.type} · INR {a.amount}</h2>
        <p>{a.rule} · {a.reference}</p><small>{a.reviewer}</small>
        {a.status==='OPEN' && <Action path={role+'/alerts/'+a.id+'/escalate'} submit={submit}>Escalate</Action>}
        {(a.status==='OPEN'||(a.status==='ESCALATED' && role==='admin')) &&
          <Action path={role+'/alerts/'+a.id+'/resolve'} submit={submit}>Resolve</Action>}
      </section>)}
    </>
    case 'Audit': return data.audit.length ? data.audit.map((a,i)=><section key={i}>
      <h2>{a.action} · {a.result}</h2><p>{a.resource_id}</p><small>{a.email} · {time(a.created_at)}</small>
    </section>) : <p>No audit events yet.</p>
    case 'Limits': return <section key={JSON.stringify(data.limits)}><h2>INR policy · UTC day</h2>
      <Form path="admin/limits" submit={submit} button="Save limits">
        {Object.entries(data.limits).map(([key,value])=><label key={key} className="capitalize">{label(key)}
          <input type="number" min={key==='daily_count'?1:0.01} step={key==='daily_count'?1:0.01}
            required name={key} defaultValue={value}/></label>)}
      </Form></section>
    case 'Users': return <>
      <p>Role changes require a verified user without a customer profile. Access changes end existing sessions.</p>
      {data.users.map(u=><section key={u.id}><h2>{u.email}</h2><p>{u.role} · {u.verified?u.status:'Unverified'}</p>
        {u.id!==account.id && u.verified && [u.status==='ACTIVE'?'suspend':'activate','employee','customer','admin']
          .filter(action=>action.toUpperCase()!==u.role).map(action=>
            <Action key={action} path={'admin/users/'+u.id+'/'+action} submit={submit}
              confirm={action+' — '+u.email+'?'}>{['activate','suspend'].includes(action)?action:'Set role: '+action}</Action>)}
      </section>)}
    </>
    case 'Reports': return <div className="bank-grid">
      <section><h2>Simulated bank totals</h2>
        <p>Customer balances · INR {data.report.deposits}</p><p>Opened accounts · {data.report.accounts}</p>
        <p>Ledger discrepancies · {data.report.discrepancies}</p>
        <p>Unresolved alerts · {data.alerts.filter(a=>a.status!=='RESOLVED').length}</p>
        <Link className="text-emerald-800 underline" to="/status">Check system health</Link>
      </section>
      <section><h2>Gross volume · {data.history.length} postings</h2>
        <Chart rows={data.history} field="type" categories={['DEPOSIT','WITHDRAWAL','TRANSFER','REVERSAL']}/>
      </section>
    </div>
  }
}

export default function Banking(props) {
  return <div className="banking"><Panel {...props}/></div>
}
