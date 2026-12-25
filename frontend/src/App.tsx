// Placeholder until step 4 adds routing and pages. It renders the design tokens so they can be checked in the
// browser: surfaces, text levels, the accent, and the four statuses (word + colour, never colour alone).
const statuses = [
  { label: 'Completed', className: 'bg-success-tint text-success' },
  { label: 'On hold', className: 'bg-hold-tint text-hold' },
  { label: 'Blocked', className: 'bg-danger-tint text-danger' },
  { label: 'Rejected', className: 'bg-neutral-tint text-neutral' },
]

function App() {
  return (
    <main className="mx-auto max-w-3xl px-6 py-12">
      <h1 className="text-2xl font-semibold">Kosh</h1>
      <p className="mt-1 text-muted">Design tokens. Pages arrive in the next steps.</p>

      <section className="mt-8 rounded-card bg-surface p-6 shadow-card">
        <p className="text-sm text-muted">Balance</p>
        <p className="mt-1 text-3xl font-semibold tabular-nums">₹37,700.00</p>
        <div className="mt-6 flex flex-wrap gap-2">
          {statuses.map((s) => (
            <span key={s.label} className={`rounded-full px-2.5 py-0.5 text-sm font-medium ${s.className}`}>
              {s.label}
            </span>
          ))}
        </div>
        <div className="mt-6 flex gap-3">
          <button
            type="button"
            className="rounded-control bg-accent px-4 py-2 text-sm font-medium text-white hover:bg-accent-hover"
          >
            Send money
          </button>
          <input
            aria-label="Sample input"
            placeholder="Amount"
            className="rounded-control border border-control px-3 py-2 text-sm placeholder:text-muted"
          />
        </div>
      </section>
    </main>
  )
}

export default App
