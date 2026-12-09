import { useEffect, useMemo, useState } from 'react'
import { api, tokens } from './api'

const emptyStudent = { name: '', rollno: '', qualification: '', course: '', year: '', halTickatno: '' }

function App() {
  const [token, setToken] = useState(tokens.get())
  const [mode, setMode] = useState('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [students, setStudents] = useState([])
  const [query, setQuery] = useState('')
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [editing, setEditing] = useState(null)
  const [form, setForm] = useState(emptyStudent)
  const [showForm, setShowForm] = useState(false)
  const [selected, setSelected] = useState('')
  const [chatOpen, setChatOpen] = useState(false)
  const [chatMessages, setChatMessages] = useState([{ role: 'assistant', content: 'Hi! I’m Maven Assistant. Ask me how to use your student portal.' }])
  const [chatInput, setChatInput] = useState('')
  const [chatBusy, setChatBusy] = useState(false)

  const filtered = useMemo(() => students.filter(s =>
    [s.name, s.course, s.qualification, s.rollno].join(' ').toLowerCase().includes(query.toLowerCase())
  ), [students, query])

  const flash = (message, isError = false) => {
    setNotice(isError ? '' : message); setError(isError ? message : '')
  }

  async function loadStudents() {
    setBusy(true); setError('')
    try { setStudents(await api.students() || []) }
    catch (e) { flash(e.message, true) }
    finally { setBusy(false) }
  }

  useEffect(() => { if (token) loadStudents() }, [token])

  async function submitAuth(e) {
    e.preventDefault(); setBusy(true); flash('')
    try {
      if (mode === 'register') {
        await api.register(email, password)
        flash('Account created. Check your inbox for the email verification link, then sign in.')
        setMode('login')
      } else if (mode === 'login') {
        await api.login(email, password); setToken(tokens.get())
      } else if (mode === 'forgot') {
        await api.forgotPassword(email)
        flash('If the account exists and is verified, a password reset link has been sent.')
      }
    } catch (e) { flash(e.message, true) }
    finally { setBusy(false) }
  }

  async function submitStudent(e) {
    e.preventDefault(); setBusy(true); flash('')
    const payload = {
      name: form.name.trim(), rollno: Number(form.rollno),
      qualification: form.qualification.trim(), course: form.course.trim(),
      year: Number(form.year), halTickatno: Number(form.halTickatno)
    }
    try {
      if (editing) await api.updateStudent(editing, payload)
      else await api.createStudent(payload)
      setShowForm(false); setEditing(null); setForm(emptyStudent)
      flash(editing ? 'Student record updated.' : 'Student added successfully.')
      await loadStudents()
    } catch (e) { flash(e.message, true) }
    finally { setBusy(false) }
  }

  function editStudent(student) {
    setEditing(student.id)
    setForm({ name: student.name || '', rollno: student.rollno ?? '', qualification: student.qualification || '',
      course: student.course || '', year: student.year ?? '', halTickatno: student.halTickatno ?? '' })
    setShowForm(true)
  }

  async function removeStudent(id) {
    if (!window.confirm('Delete this student record? This cannot be undone.')) return
    setBusy(true)
    try { await api.deleteStudent(id); flash('Student deleted.'); await loadStudents() }
    catch (e) { flash(e.message, true) }
    finally { setBusy(false) }
  }

  async function sendChat(e) {
    e.preventDefault()
    const message = chatInput.trim()
    if (!message || chatBusy) return
    setChatMessages(previous => [...previous, { role: 'user', content: message }])
    setChatInput('')
    setChatBusy(true)
    try {
      const result = await api.chat(message)
      setChatMessages(previous => [...previous, { role: 'assistant', content: result.answer }])
    } catch (e) {
      setChatMessages(previous => [...previous, { role: 'assistant', content: e.message || 'The assistant is temporarily unavailable. Please try again.' }])
    } finally {
      setChatBusy(false)
    }
  }

  async function signOut() {
    await api.logout(); setToken(null); setStudents([]); setMode('login')
  }

  async function verifyFromUrl() {
    const params = new URLSearchParams(window.location.search)
    const verifyToken = params.get('token')
    if (window.location.pathname.includes('verify-email') && verifyToken) {
      setBusy(true)
      try { await api.verifyEmail(verifyToken); flash('Email verified. You can now sign in.') }
      catch (e) { flash(e.message, true) }
      finally { setBusy(false); window.history.replaceState({}, '', '/') }
    }
    const resetToken = params.get('resetToken')
    if (resetToken) { setSelected(resetToken); setMode('reset'); window.history.replaceState({}, '', '/') }
  }

  useEffect(() => { verifyFromUrl() }, [])

  async function doReset(e) {
    e.preventDefault(); setBusy(true)
    const data = new FormData(e.currentTarget)
    try { await api.resetPassword(selected, data.get('newPassword')); flash('Password reset successfully. Please sign in.'); setMode('login') }
    catch (e) { flash(e.message, true) }
    finally { setBusy(false) }
  }

  if (!token) return <main className="auth-shell">
    <section className="auth-art">
      <div className="brand"><span className="brand-mark">M</span><span>MAVEN<span className="brand-dot">.</span></span></div>
      <div className="art-copy"><span className="eyebrow">STUDENT MANAGEMENT, SIMPLIFIED</span>
        <h1>Every student.<br/><em>One clear view.</em></h1>
        <p>A calmer, smarter space to manage student records and keep your institution moving forward.</p>
      </div>
      <div className="art-foot"><span>● Secure access</span><span>● Built for clarity</span></div>
    </section>
    <section className="auth-panel">
      <div className="auth-card">
        <div className="mobile-brand brand"><span className="brand-mark">M</span><span>MAVEN<span className="brand-dot">.</span></span></div>
        <span className="eyebrow">{mode === 'register' ? 'GET STARTED' : mode === 'forgot' ? 'ACCOUNT RECOVERY' : mode === 'reset' ? 'SECURE YOUR ACCOUNT' : 'WELCOME BACK'}</span>
        <h2>{mode === 'register' ? 'Create your account' : mode === 'forgot' ? 'Reset your password' : mode === 'reset' ? 'Choose a new password' : 'Sign in to Maven'}</h2>
        <p className="muted">{mode === 'register' ? 'Create an account to access your student portal.' : mode === 'forgot' ? 'We’ll email you a secure reset link if your account is eligible.' : mode === 'reset' ? 'Use at least 12 characters for your new password.' : 'Enter your details to continue to your workspace.'}</p>
        {notice && <div className="alert success">{notice}</div>}{error && <div className="alert danger">{error}</div>}
        {mode === 'reset' ? <form onSubmit={doReset} className="stack">
          <label>New password<input name="newPassword" type="password" minLength="12" maxLength="72" required placeholder="At least 12 characters"/></label>
          <button className="primary" disabled={busy}>{busy ? 'Please wait…' : 'Update password'} <span>→</span></button>
        </form> : <form onSubmit={submitAuth} className="stack">
          <label>Email address<input type="email" value={email} onChange={e => setEmail(e.target.value)} autoComplete="email" required placeholder="you@example.com"/></label>
          {mode !== 'forgot' && <label>Password<input type="password" value={password} onChange={e => setPassword(e.target.value)} autoComplete={mode === 'register' ? 'new-password' : 'current-password'} minLength={mode === 'register' ? 12 : 1} maxLength="72" required placeholder={mode === 'register' ? 'At least 12 characters' : 'Enter your password'}/></label>}
          {mode === 'login' && <button type="button" className="text-button forgot" onClick={() => { setMode('forgot'); flash('') }}>Forgot password?</button>}
          <button className="primary" disabled={busy}>{busy ? 'Please wait…' : mode === 'register' ? 'Create account' : mode === 'forgot' ? 'Send reset link' : 'Sign in'} <span>→</span></button>
        </form>}
        <div className="auth-switch">{mode === 'register' ? <>Already have an account? <button onClick={() => setMode('login')}>Sign in</button></> : <>New to Maven? <button onClick={() => { setMode('register'); flash('') }}>Create an account</button></>}</div>
        {mode !== 'login' && <button className="text-button back" onClick={() => { setMode('login'); flash('') }}>← Back to sign in</button>}
        <p className="fine-print">Protected by secure authentication · Maven Student Portal</p>
      </div>
    </section>
  </main>

  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><span className="brand-mark">M</span><span>MAVEN<span className="brand-dot">.</span></span></div>
      <div className="side-label">WORKSPACE</div>
      <button className="nav-item active"><span>▦</span> Overview</button>
      <button className="nav-item" onClick={() => document.getElementById('student-list')?.scrollIntoView({ behavior: 'smooth' })}><span>♙</span> Students</button>
      <div className="sidebar-bottom"><div className="secure-tag"><span>◈</span><div><b>Secure workspace</b><small>JWT authenticated</small></div></div><button className="nav-item signout" onClick={signOut}><span>↪</span> Sign out</button></div>
    </aside>
    <main className="main-area">
      <header className="topbar"><div><span className="crumb">Workspace</span><span className="slash">/</span><b>Overview</b></div><div className="top-right"><span className="live-dot"/> API connected <span className="avatar">{(email || 'M').charAt(0).toUpperCase()}</span></div></header>
      <section className="content">
        <div className="page-heading"><div><span className="eyebrow">YOUR INSTITUTION AT A GLANCE</span><h1>Good to see you<span className="brand-dot">.</span></h1><p className="muted">Here’s what’s happening with your student records.</p></div><button className="primary add-button" onClick={() => { setEditing(null); setForm(emptyStudent); setShowForm(true) }}>＋ Add student</button></div>
        {notice && <div className="alert success">{notice}</div>}{error && <div className="alert danger">{error}</div>}
        <div className="stats-grid">
          <article className="stat-card"><div className="stat-top"><span>Total students</span><span className="stat-icon purple">♙</span></div><strong>{students.length}</strong><small>Records in your database</small></article>
          <article className="stat-card"><div className="stat-top"><span>Courses represented</span><span className="stat-icon blue">▤</span></div><strong>{new Set(students.map(s => s.course).filter(Boolean)).size}</strong><small>Unique courses</small></article>
          <article className="stat-card"><div className="stat-top"><span>Qualifications</span><span className="stat-icon amber">✧</span></div><strong>{new Set(students.map(s => s.qualification).filter(Boolean)).size}</strong><small>Education levels</small></article>
        </div>
        {showForm && <section className="form-card"><div className="section-head"><div><span className="eyebrow">STUDENT DETAILS</span><h2>{editing ? 'Update student' : 'Add a student'}</h2></div><button className="icon-button" onClick={() => setShowForm(false)}>✕</button></div>
          <form className="student-form" onSubmit={submitStudent}>
            {[
              ['name','Full name','text'],['rollno','Roll number','number'],['qualification','Qualification','text'],
              ['course','Course','text'],['year','Year','number'],['halTickatno','Hall ticket number','number']
            ].map(([key,label,type]) => <label key={key}>{label}<input type={type} min={type === 'number' ? '1' : undefined} required value={form[key]} onChange={e => setForm({ ...form, [key]: e.target.value })} placeholder={label}/></label>)}
            <div className="form-actions"><button type="button" className="secondary" onClick={() => setShowForm(false)}>Cancel</button><button className="primary" disabled={busy}>{busy ? 'Saving…' : editing ? 'Save changes' : 'Create student'}</button></div>
          </form><p className="hint">Creating, editing and deleting records requires an ADMIN account. The server enforces this permission.</p>
        </section>}
        <section className="table-card" id="student-list"><div className="section-head"><div><span className="eyebrow">DIRECTORY</span><h2>Student records <span className="count">{students.length}</span></h2></div><div className="table-tools"><input className="search" value={query} onChange={e => setQuery(e.target.value)} placeholder="⌕  Search students…"/><button className="secondary refresh" onClick={loadStudents} disabled={busy}>↻ Refresh</button></div></div>
          <div className="table-wrap"><table><thead><tr><th>STUDENT</th><th>ROLL NO.</th><th>QUALIFICATION</th><th>COURSE</th><th>YEAR</th><th>HALL TICKET</th><th>ACTIONS</th></tr></thead>
            <tbody>{busy && students.length === 0 ? <tr><td colSpan="7" className="empty">Loading student records…</td></tr> : filtered.length === 0 ? <tr><td colSpan="7" className="empty">{query ? 'No matching students found.' : 'No student records yet. Add your first student to get started.'}</td></tr> : filtered.map(s => <tr key={s.id}><td><div className="student-cell"><span className="student-avatar">{(s.name || '?').charAt(0).toUpperCase()}</span><b>{s.name}</b></div></td><td>{s.rollno}</td><td>{s.qualification}</td><td>{s.course}</td><td>{s.year}</td><td>{s.halTickatno}</td><td><div className="actions"><button title="Edit" onClick={() => editStudent(s)}>✎</button><button title="Delete" onClick={() => removeStudent(s.id)}>⌫</button></div></td></tr>)}</tbody>
          </table></div><div className="table-footer">Showing <b>{filtered.length}</b> of <b>{students.length}</b> records <span>Live data from Spring Boot API</span></div>
        </section>
        <footer className="footer">Maven Student Portal <span>Built with React · Spring Boot · JWT</span></footer>
        <div className="ai-chat-root">
          {chatOpen && <section className="ai-chat-panel" aria-label="Maven AI assistant">
            <header className="ai-chat-header">
              <div><span className="ai-chat-symbol">✦</span><div><b>Maven Assistant</b><small>Powered by OpenAI</small></div></div>
              <button type="button" className="ai-chat-close" onClick={() => setChatOpen(false)} aria-label="Close assistant">×</button>
            </header>
            <div className="ai-chat-messages" aria-live="polite">
              {chatMessages.map((item, index) => <div key={index} className={`ai-chat-message ${item.role}`}>{item.content}</div>)}
              {chatBusy && <div className="ai-chat-message assistant typing">Thinking…</div>}
            </div>
            <form className="ai-chat-form" onSubmit={sendChat}>
              <textarea value={chatInput} onChange={e => setChatInput(e.target.value)}
                onKeyDown={e => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); sendChat(e) } }}
                maxLength={2000} rows={2} placeholder="Ask about your Maven portal…" aria-label="Message Maven Assistant" />
              <button type="submit" disabled={chatBusy || !chatInput.trim()}>Send <span>↑</span></button>
            </form>
            <p className="ai-chat-note">Portal help only in this first release. Live student-data answers are coming next.</p>
          </section>}
          <button type="button" className="ai-chat-launcher" onClick={() => setChatOpen(open => !open)}>
            <span>✦</span> {chatOpen ? 'Close assistant' : 'Ask Maven AI'}
          </button>
        </div>
      </section>
    </main>
  </div>
}

export default App
