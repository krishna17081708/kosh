import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { sendMoney, type TransferOutcome } from '../api/endpoints'
import { formatRupees, parseAmountInput } from '../lib/money'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { StatusBadge } from '../ui/StatusBadge'
import { TextField } from '../ui/TextField'
import { describeMoneyError, type Field } from './messages'
import { linkButtonClass } from '../ui/linkButton'
import { Reference, ResultPanel, UnknownOutcome } from './OutcomeParts'
import { useMoneyIntent } from './useMoneyIntent'

type Body = { recipientEmail: string; amount: string; note?: string }
const runSend = (body: Body, key: string) => sendMoney(body, key)
const NOTE_MAX = 140

export function SendMoneyPage() {
  const [form, setForm] = useState({ recipientEmail: '', amount: '', note: '' })
  const [errors, setErrors] = useState<Partial<Record<Field, string>>>({})
  const intent = useMoneyIntent(runSend)
  const refs = { recipientEmail: useRef<HTMLInputElement>(null), amount: useRef<HTMLInputElement>(null), note: useRef<HTMLInputElement>(null) }

  function update(field: Field, value: string) {
    setForm((f) => ({ ...f, [field]: value }))
    setErrors((e) => ({ ...e, [field]: undefined }))
    intent.reset() // a changed form is a different intent, so it must get a new key
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    const found: Partial<Record<Field, string>> = {}
    const email = form.recipientEmail.trim()
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) found.recipientEmail = 'Enter the email address of a Kosh user.'
    const amount = parseAmountInput(form.amount)
    if (!amount.ok) found.amount = amount.error
    if (form.note.trim().length > NOTE_MAX) found.note = `Use at most ${NOTE_MAX} characters.`
    setErrors(found)
    const first = (['recipientEmail', 'amount', 'note'] as const).find((f) => found[f])
    if (first || !amount.ok) return refs[first ?? 'amount'].current?.focus()
    intent.submit({ recipientEmail: email, amount: amount.value, note: form.note.trim() || undefined })
  }


  const problem = intent.error && !intent.unknownOutcome ? describeMoneyError(intent.error) : null
  // A server "no" that belongs to a field: move focus there, so the user hears the message and can fix it at once.
  const problemField = problem?.field
  useEffect(() => {
    if (problemField) refs[problemField].current?.focus()
    // Runs when a new error arrives (intent.error changes identity), not on every keystroke.
  }, [intent.error]) // eslint-disable-line react-hooks/exhaustive-deps -- `refs` is rebuilt each render; its .current values are stable
  if (intent.result) return <Outcome result={intent.result} onAnother={() => { intent.reset(); setForm({ recipientEmail: '', amount: '', note: '' }) }} />

  const fieldError = (f: Field) => errors[f] ?? (problem?.field === f ? problem.message : undefined)
  const locked = intent.unknownOutcome

  return (
    <section className="max-w-md">
      {/* React 19 hoists <title> into <head>: each page names itself for tabs and screen readers. */}
      <title>Send money · Kosh</title>
      <h1 className="text-2xl font-semibold text-ink">Send money</h1>
      <p className="mt-1 text-muted">Send to another Kosh user by their email address.</p>
      <form onSubmit={onSubmit} noValidate className="mt-6 space-y-4 rounded-card bg-surface p-6 shadow-card">
        {problem && !problem.field && <Alert>{problem.message}</Alert>}
        <TextField ref={refs.recipientEmail} label="Recipient's email" type="email" autoComplete="off" value={form.recipientEmail}
          readOnly={locked} error={fieldError('recipientEmail')} onChange={(e) => update('recipientEmail', e.target.value)} />
        <TextField ref={refs.amount} label="Amount (₹)" inputMode="decimal" autoComplete="off" value={form.amount}
          hint="Up to ₹50,000.00 per transfer and ₹1,00,000.00 a day." readOnly={locked} error={fieldError('amount')}
          onChange={(e) => update('amount', e.target.value)} />
        <TextField ref={refs.note} label="Note (optional)" autoComplete="off" value={form.note} readOnly={locked}
          hint={`What it's for, e.g. "lunch" or "rent". ${form.note.length}/${NOTE_MAX}`} error={fieldError('note')}
          onChange={(e) => update('note', e.target.value)} />
        {locked ? (
          <UnknownOutcome onRetry={intent.retry} retrying={intent.submitting} />
        ) : (
          <Button type="submit" loading={intent.submitting} loadingText="Sending…" className="w-full">
            Send money
          </Button>
        )}
      </form>
    </section>
  )
}

/** Three final outcomes, each saying what happened to the money and what happens next. No fraud details (D18). */
function Outcome({ result, onAnother }: { result: TransferOutcome; onAnother: () => void }) {
  const actions = (
    <>
      <Button variant="secondary" onClick={onAnother}>Send another</Button>
      <Link to="/" className={linkButtonClass('primary')}>Go to dashboard</Link>
    </>
  )
  switch (result.outcome) {
    case 'COMPLETED': {
      const t = result.transfer
      return (
        <ResultPanel title="Money sent" badge={<StatusBadge status="COMPLETED" />} actions={actions}>
          <p><span className="font-semibold tabular-nums">{formatRupees(t.amount)}</span> was sent to {t.recipientEmail}.</p>
          <Reference value={t.reference} />
        </ResultPanel>
      )
    }
    case 'ON_HOLD': {
      const t = result.transfer
      return (
        <ResultPanel title="Transfer on hold" badge={<StatusBadge status="PENDING_REVIEW" />} actions={actions}>
          <p>
            <span className="font-semibold tabular-nums">{formatRupees(t.amount)}</span> to {t.recipientEmail} is waiting for a
            review. The money has left your balance and is held safely; {t.recipientEmail} doesn't receive it yet.
          </p>
          <p>If it's approved, it's delivered. If it's rejected, or not reviewed within 48 hours, it comes back to you.</p>
          <Reference value={t.reference} />
        </ResultPanel>
      )
    }
    case 'BLOCKED':
      return (
        <ResultPanel title="Transfer blocked" badge={<StatusBadge status="BLOCKED" />} actions={actions}>
          <p>This transfer can't be completed. No money left your wallet.</p>
          <p>If you think this is a mistake, contact support and quote the reference.</p>
          <Reference value={result.reference} />
        </ResultPanel>
      )
  }
}
