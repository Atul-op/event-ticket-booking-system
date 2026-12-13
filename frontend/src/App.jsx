import { useCallback, useEffect, useState } from 'react'
import {
  Ticket, CalendarDays, MapPin, Search,
  LogOut, Plus, Pencil, Trash2, X
} from 'lucide-react'
import toast, { Toaster } from 'react-hot-toast'

const money = n => new Intl.NumberFormat('en-IN', {
  style: 'currency', currency: 'INR'
}).format(n)

const formatDate = date => new Date(date).toLocaleString('en-IN', {
  dateStyle: 'medium', timeStyle: 'short'
})

const localDate = value => {
  const date = new Date(value)
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000)
    .toISOString().slice(0, 16)
}

const categories = ['Concert', 'Conference', 'Sports', 'Theatre', 'Other']

const emptyEvent = {
  eventCode: '', name: '', venue: '', category: 'Concert',
  dateTime: '', ticketPrice: '', availableSeats: ''
}

const emptyFilters = {
  name: '', venue: '', category: '', startDate: '',
  endDate: '', minPrice: '', maxPrice: ''
}

async function api(path, token, method = 'GET', body) {
  const response = await fetch(`/api${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    ...(body !== undefined ? { body: JSON.stringify(body) } : {})
  })

  const data = await response.json().catch(() => null)

  if (!response.ok) {
    const message = Object.values(data?.errors || {}).join('. ')
      || data?.detail
      || (response.status === 401 ? 'Authentication required or expired'
        : response.status === 403 ? 'Access denied'
        : `Request failed (${response.status})`)

    const error = new Error(message)
    error.status = response.status
    throw error
  }

  return data
}

function Field({ label, children }) {
  return (
    <label className="field">
      <span>{label}</span>
      {children}
    </label>
  )
}

function AuthPage({ onLogin }) {
  const [register, setRegister] = useState(false)
  const [form, setForm] = useState({
    name: '', email: '', password: ''
  })
  const [busy, setBusy] = useState(false)

  async function submit(e) {
    e.preventDefault()
    setBusy(true)

    try {
      if (register) {
        await api('/auth/register', null, 'POST', form)
        toast.success('Account created. Sign in to continue.')
        setRegister(false)
      } else {
        const data = await api('/auth/login', null, 'POST', {
          email: form.email, password: form.password
        })
        onLogin(data)
        toast.success('Welcome to Eventora')
      }
    } catch (error) {
      toast.error(error.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="auth-layout">
      <section className="auth-hero">
        <Ticket size={48} />
        <p className="eyebrow">EVENTORA</p>
        <h1>Life happens<br />live.</h1>
        <p>Discover experiences. Make memories.
          Find your next extraordinary event.</p>
      </section>

      <section className="auth-form">
        <form onSubmit={submit} className="panel max-w-md w-full">
          <p className="eyebrow">YOUR NEXT EXPERIENCE</p>
          <h2 className="text-3xl font-bold mb-6">
            {register ? 'Create an account' : 'Welcome back'}
          </h2>

          {register && (
            <Field label="Full name">
              <input required maxLength={100}
                value={form.name}
                onChange={e => setForm({
                  ...form, name: e.target.value
                })} />
            </Field>
          )}

          <Field label="Email address">
            <input required type="email" value={form.email}
              onChange={e => setForm({
                ...form, email: e.target.value
              })} />
          </Field>

          <Field label="Password">
            <input required type="password"
              minLength={register ? 8 : undefined}
              value={form.password}
              onChange={e => setForm({
                ...form, password: e.target.value
              })} />
          </Field>

          <button className="btn primary w-full mt-4" disabled={busy}>
            {busy ? 'Please wait...' : register ? 'Register' : 'Sign in'}
          </button>

          <button type="button"
            className="text-sm text-center w-full mt-5 underline"
            onClick={() => setRegister(!register)}>
            {register ? 'Already have an account? Sign in'
              : 'New here? Create an account'}
          </button>
        </form>
      </section>
    </main>
  )
}

function App() {
  const [auth, setAuth] = useState(() => {
    try {
      return JSON.parse(sessionStorage.getItem('eventora-auth'))
    } catch {
      return null
    }
  })

  const [page, setPage] = useState('events')
  const [events, setEvents] = useState([])
  const [bookings, setBookings] = useState([])
  const [filters, setFilters] = useState(emptyFilters)
  const [draft, setDraft] = useState(null)
  const [editing, setEditing] = useState(null)
  const [modal, setModal] = useState(null)
  const [quantity, setQuantity] = useState(1)
  const [busy, setBusy] = useState(false)

  const token = auth?.token
  const isAdmin = auth?.user?.role === 'ADMIN'

  const refresh = useCallback(async () => {
    if (!token) return

    try {
      if (page === 'bookings') {
        setBookings(await api('/bookings/me', token))
      } else {
        setEvents(await api('/events', token))
      }
    } catch (error) {
      toast.error(error.message)
    }
  }, [token, page])

  useEffect(() => {
    refresh()
  }, [refresh])

  function login(data) {
    sessionStorage.setItem('eventora-auth', JSON.stringify(data))
    setAuth(data)
    setPage('events')
  }

  function logout() {
    sessionStorage.removeItem('eventora-auth')
    setAuth(null)
    setEvents([])
    setBookings([])
    setDraft(null)
    setModal(null)
    setFilters(emptyFilters)
    setPage('events')
  }

  async function run(action) {
    setBusy(true)

    try {
      await action()
    } catch (error) {
      toast.error(error.message)
    } finally {
      setBusy(false)
    }
  }

  async function search(e) {
    e.preventDefault()

    await run(async () => {
      const params = new URLSearchParams()

      Object.entries(filters).forEach(([key, value]) => {
        if (value !== '') {
          params.set(key, key.endsWith('Date')
            ? new Date(value).toISOString() : value)
        }
      })

      setEvents(await api(`/events/search?${params}`, token))
    })
  }

  function openQuantity(event, mode) {
    setModal({ event, mode })
    setQuantity(1)
  }

  function submitQuantity(e) {
    e.preventDefault()

    run(async () => {
      const booking = modal.mode === 'book'

      await api(
        `/events/${modal.event.id}/${booking ? 'book' : 'add-seats'}`,
        token, 'POST',
        booking ? { tickets: Number(quantity) }
          : { seats: Number(quantity) }
      )

      toast.success(booking ? 'Tickets confirmed!' : 'Seats added')
      setModal(null)
      await refresh()
    })
  }

  function cancelBooking(id) {
    if (!window.confirm('Cancel this booking?')) return

    run(async () => {
      await api(`/bookings/${id}/cancel`, token, 'POST')
      toast.success('Booking cancelled')
      await refresh()
    })
  }

  function editEvent(event) {
    setEditing(event.id)
    setDraft({
      ...event,
      dateTime: localDate(event.dateTime)
    })
  }

  function saveEvent(e) {
    e.preventDefault()

    run(async () => {
      const payload = {
        eventCode: draft.eventCode,
        name: draft.name,
        venue: draft.venue,
        category: draft.category,
        dateTime: new Date(draft.dateTime).toISOString(),
        ticketPrice: Number(draft.ticketPrice),
        ...(!editing
          ? { availableSeats: Number(draft.availableSeats) } : {})
      }

      await api(editing ? `/events/${editing}` : '/events',
        token, editing ? 'PUT' : 'POST', payload)

      toast.success(editing ? 'Event updated' : 'Event published')
      setDraft(null)
      setEditing(null)
      await refresh()
    })
  }

  function deleteEvent(id) {
    if (!window.confirm('Delete this event?')) return

    run(async () => {
      await api(`/events/${id}`, token, 'DELETE')
      toast.success('Event deleted')
      await refresh()
    })
  }

  if (!auth) {
    return (
      <>
        <Toaster position="top-right" />
        <AuthPage onLogin={login} />
      </>
    )
  }

  return (
    <>
      <Toaster position="top-right" />

      <header className="navbar">
        <button className="brand" onClick={() => setPage('events')}>
          <Ticket size={24} /> eventora.
        </button>

        <nav className="flex flex-wrap items-center gap-2">
          <button className={`nav-link ${page === 'events' ? 'active' : ''}`}
            onClick={() => setPage('events')}>
            Explore
          </button>

          <button className={`nav-link ${page === 'bookings' ? 'active' : ''}`}
            onClick={() => setPage('bookings')}>
            My bookings
          </button>

          {isAdmin && (
            <button className={`nav-link ${page === 'admin' ? 'active' : ''}`}
              onClick={() => setPage('admin')}>
              Admin
            </button>
          )}
        </nav>

        <div className="flex items-center gap-3">
          <span className="hidden sm:block text-sm">{auth.user.name}</span>
          <button className="icon-btn" onClick={logout} aria-label="Sign out">
            <LogOut size={18} />
          </button>
        </div>
      </header>

      <main className="container-main">

        {page === 'events' && (
          <>
            <section className="hero">
              <p className="eyebrow">MAKE YOUR NEXT MEMORY</p>
              <h1>Experiences worth<br />showing up for.</h1>
              <p>Explore live music, sports, conferences and more.</p>
            </section>

            <form className="panel filters" onSubmit={search}>

              {[
                ['name', 'Event name', 'text'],
                ['venue', 'Venue', 'text'],
                ['startDate', 'From date', 'datetime-local'],
                ['endDate', 'Until date', 'datetime-local'],
                ['minPrice', 'Min price ₹', 'number'],
                ['maxPrice', 'Max price ₹', 'number']
              ].map(([key, label, type]) => (
                <Field label={label} key={key}>
                  <input type={type}
                    min={type === 'number' ? 0 : undefined}
                    value={filters[key]}
                    onChange={e => setFilters({
                      ...filters, [key]: e.target.value
                    })} />
                </Field>
              ))}

              <Field label="Category">
                <select value={filters.category}
                  onChange={e => setFilters({
                    ...filters, category: e.target.value
                  })}>
                  <option value="">All categories</option>
                  {categories.map(c => <option key={c}>{c}</option>)}
                </select>
              </Field>

              <div className="flex gap-2 items-end">
                <button className="btn primary flex-1" disabled={busy}>
                  <Search size={16} /> Search
                </button>

                <button type="button" className="btn secondary"
                  onClick={() => {
                    setFilters(emptyFilters)
                    refresh()
                  }}>
                  Reset
                </button>
              </div>
            </form>

            <div className="section-heading">
              <h2>Upcoming events</h2>
              <span>{events.length} experiences</span>
            </div>

            <div className="event-grid">
              {events.map(event => {
                const unavailable = event.availableSeats === 0
                  || new Date(event.dateTime) <= new Date()

                return (
                  <article className="event-card" key={event.id}>
                    <div className="event-art">
                      <span>{event.category}</span>
                      <Ticket size={72} strokeWidth={0.7} />
                      <small>{event.eventCode}</small>
                    </div>

                    <div className="p-5">
                      <h3 className="text-xl font-bold mb-3">{event.name}</h3>

                      <p className="event-meta">
                        <MapPin size={16} /> {event.venue}
                      </p>
                      <p className="event-meta">
                        <CalendarDays size={16} /> {formatDate(event.dateTime)}
                      </p>

                      <div className="flex justify-between items-center my-5">
                        <strong className="text-xl">{money(event.ticketPrice)}</strong>
                        <span className="muted text-sm">
                          {event.availableSeats} seats left
                        </span>
                      </div>

                      <button className="btn primary w-full"
                        disabled={unavailable || busy}
                        onClick={() => openQuantity(event, 'book')}>
                        {unavailable ? 'Unavailable' : 'Book tickets'}
                      </button>
                    </div>
                  </article>
                )
              })}
            </div>

            {events.length === 0 &&
              <div className="empty">No matching upcoming events.</div>}
          </>
        )}

        {page === 'bookings' && (
          <>
            <div className="section-heading">
              <h2>My bookings</h2>
              <span>{bookings.length} bookings</span>
            </div>

            {bookings.map(booking => (
              <article className="panel booking-card" key={booking.id}>
                <div>
                  <span className="eyebrow">BOOKING #{booking.id}</span>
                  <h3 className="text-xl font-bold">{booking.eventName}</h3>
                  <p className="muted">{booking.eventVenue}</p>
                  <p className="muted">{formatDate(booking.eventDateTime)}</p>
                  <p className="mt-2">{booking.tickets} tickets · {money(booking.totalPrice)}</p>
                </div>

                <div className="flex flex-col gap-3 items-start sm:items-end">
                  <span className={`status ${booking.status.toLowerCase()}`}>
                    {booking.status}
                  </span>

                  {booking.status === 'CONFIRMED'
                    && new Date(booking.eventDateTime) > new Date() && (
                      <button className="btn secondary" disabled={busy}
                        onClick={() => cancelBooking(booking.id)}>
                        Cancel booking
                      </button>
                    )}
                </div>
              </article>
            ))}

            {bookings.length === 0 &&
              <div className="empty">Your booked experiences will appear here.</div>}
          </>
        )}

        {page === 'admin' && isAdmin && (
          <>
            <div className="section-heading">
              <h2>Event management</h2>
              <button className="btn primary"
                onClick={() => {
                  setEditing(null)
                  setDraft({ ...emptyEvent })
                }}>
                <Plus size={18} /> Create event
              </button>
            </div>

            <div className="panel overflow-x-auto">
              <table>
                <thead>
                  <tr>
                    {['Code', 'Event', 'Date', 'Price', 'Seats', 'Actions']
                      .map(label => <th key={label}>{label}</th>)}
                  </tr>
                </thead>
                <tbody>
                  {events.map(event => (
                    <tr key={event.id}>
                      <td>{event.eventCode}</td>
                      <td><strong>{event.name}</strong><br />{event.venue}</td>
                      <td>{formatDate(event.dateTime)}</td>
                      <td>{money(event.ticketPrice)}</td>
                      <td>{event.availableSeats}</td>
                      <td>
                        <div className="flex gap-2">
                          <button className="icon-btn"
                            aria-label="Edit event"
                            onClick={() => editEvent(event)}>
                            <Pencil size={16} />
                          </button>
                          <button className="icon-btn"
                            aria-label="Add seats"
                            onClick={() => openQuantity(event, 'seats')}>
                            <Plus size={16} />
                          </button>
                          <button className="icon-btn danger"
                            aria-label="Delete event"
                            disabled={busy}
                            onClick={() => deleteEvent(event.id)}>
                            <Trash2 size={16} />
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {!events.length && <p className="empty">Create your first event.</p>}
            </div>
          </>
        )}
      </main>

      {modal && (
        <div className="overlay">
          <form className="panel modal" role="dialog"
            aria-modal="true" onSubmit={submitQuantity}>

            <div className="section-heading">
              <h2>{modal.mode === 'book' ? 'Book tickets' : 'Add seats'}</h2>
              <button type="button" className="icon-btn"
                aria-label="Close"
                onClick={() => setModal(null)}><X /></button>
            </div>

            <h3 className="font-semibold mb-4">{modal.event.name}</h3>

            <Field label="Quantity">
              <input type="number" required min="1" step="1"
                max={modal.mode === 'book'
                  ? modal.event.availableSeats : undefined}
                value={quantity}
                onChange={e => setQuantity(e.target.value)} />
            </Field>

            {modal.mode === 'book' && (
              <div className="total">
                <span>Total price</span>
                <strong>{money(modal.event.ticketPrice * quantity)}</strong>
              </div>
            )}

            <button className="btn primary w-full mt-4" disabled={busy}>
              {busy ? 'Processing...' : 'Confirm'}
            </button>
          </form>
        </div>
      )}

      {draft && (
        <div className="overlay">
          <form className="panel modal" role="dialog"
            aria-modal="true" onSubmit={saveEvent}>

            <div className="section-heading">
              <h2>{editing ? 'Edit event' : 'Create event'}</h2>
              <button type="button" className="icon-btn"
                aria-label="Close"
                onClick={() => setDraft(null)}><X /></button>
            </div>

            {[
              ['eventCode', 'Event code', 'text'],
              ['name', 'Event name', 'text'],
              ['venue', 'Venue', 'text'],
              ['dateTime', 'Date and time', 'datetime-local'],
              ['ticketPrice', 'Ticket price ₹', 'number'],
              ...(!editing ? [['availableSeats', 'Available seats', 'number']] : [])
            ].map(([key, label, type]) => (
              <Field label={label} key={key}>
                <input required type={type}
                  min={type === 'number' ? 0 : undefined}
                  step={key === 'ticketPrice' ? '0.01' : '1'}
                  value={draft[key]}
                  onChange={e => setDraft({
                    ...draft, [key]: e.target.value
                  })} />
              </Field>
            ))}

            <Field label="Category">
              <select value={draft.category}
                onChange={e => setDraft({
                  ...draft, category: e.target.value
                })}>
                {categories.map(c => <option key={c}>{c}</option>)}
              </select>
            </Field>

            <button className="btn primary w-full mt-4" disabled={busy}>
              {busy ? 'Saving...' : 'Save event'}
            </button>
          </form>
        </div>
      )}

      <footer className="footer">
        Eventora · Experiences worth showing up for.
      </footer>
    </>
  )
}

export default App