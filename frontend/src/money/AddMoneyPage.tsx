import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { topUp } from '../api/endpoints'
import { formatRupees, parseAmountInput } from '../lib/money'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { TextField } from '../ui/TextField'
import { describeMoneyError } from './messages'
import { linkButtonClass } from '../ui/linkButton'
import { Reference, ResultPanel, UnknownOutcome } from './OutcomeParts'
import { useMoneyIntent } from './useMoneyIntent'

const runTopUp = (amount: string, key: string) => topUp(amount, key)

/** Add money: a simulated top-up from outside Kosh (SYSTEM_FUNDING → your wallet). */
export function AddMoneyPage() {
  const [amount, setAmount] = useState('')
  const [fieldError, setFieldError] = useState<string>()
  const intent = useMoneyIntent(runTopUp)
  const amountRef = useRef<HTMLInputElement>(null)
  const problem = intent.error && !intent.unknownOutcome ? describeMoneyError(intent.error) : null
  const problemField = problem?.field
  useEffect(() => {
    if (problemField) amountRef.current?.focus() // the only field: a limit error is about the amount
  }, [intent.error, problemField])

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    const parsed = parseAmountInput(amount)
    if (!parsed.ok) return setFieldError(parsed.error)
    setFieldError(undefined)
    intent.submit(parsed.value)
  }

  if (intent.result) {
    const r = intent.result
    return (
      <ResultPanel
        title="Money added"
        actions={
          <>
            <Button
              variant="secondary"
              onClick={() => {
                intent.reset()
                setAmount('')
              }}
            >
              Add more
            </Button>
            <Link to="/" className={linkButtonClass('primary')}>
              Go to dashboard
            </Link>
          </>
        }
      >
        <p>
          <span className="font-semibold tabular-nums">{formatRupees(r.amount)}</span> was added to your wallet. New
          balance: <span className="font-semibold tabular-nums">{formatRupees(r.balance)}</span>.
        </p>
        <Reference value={r.reference} />
      </ResultPanel>
    )
  }

  return (
    <section className="max-w-md">
      {/* React 19 hoists <title> into <head>: each page names itself for tabs and screen readers. */}
      <title>Add money · Kosh</title>
      <h1 className="text-2xl font-semibold text-ink">Add money</h1>
      <p className="mt-1 text-muted">This is a simulated top-up: no real bank is involved.</p>
      <form onSubmit={onSubmit} noValidate className="mt-6 space-y-4 rounded-card bg-surface p-6 shadow-card">
        {problem && !problem.field && <Alert>{problem.message}</Alert>}
        <TextField
          ref={amountRef}
          label="Amount (₹)"
          inputMode="decimal"
          autoComplete="off"
          hint="Up to ₹50,000.00 at a time and ₹1,00,000.00 a day."
          value={amount}
          readOnly={intent.unknownOutcome}
          error={fieldError ?? (problem?.field ? problem.message : undefined)}
          onChange={(e) => {
            setAmount(e.target.value)
            setFieldError(undefined)
            intent.reset()
          }}
        />
        {intent.unknownOutcome ? (
          <UnknownOutcome onRetry={intent.retry} retrying={intent.submitting} />
        ) : (
          <Button type="submit" loading={intent.submitting} loadingText="Adding…" className="w-full">
            Add money
          </Button>
        )}
      </form>
    </section>
  )
}
