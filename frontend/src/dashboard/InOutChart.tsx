import { useId, useState, type KeyboardEvent } from 'react'
import type { DashboardSummary } from '../api/types'
import { formatDay } from '../lib/format'
import { formatRupees, formatRupeesCompact, sumForDisplay } from '../lib/money'

type Day = DashboardSummary['daily'][number]

/**
 * Daily money in (up) and money out (down) on ONE shared scale and one baseline: a diverging column chart.
 * Rejected alternative: two lines on two y-axes, which lets the chart's shape say whatever the axis ranges say.
 * Plain HTML boxes, not a chart library: 30 columns need no dependency, and we keep full control of accessibility.
 */
export function InOutChart({ daily }: { daily: Day[] }) {
  const [active, setActive] = useState<number | null>(null)
  const tableId = useId()

  const totalIn = sumForDisplay(daily.map((d) => d.moneyIn))
  const totalOut = sumForDisplay(daily.map((d) => d.moneyOut))
  const maxIn = Math.max(0, ...daily.map((d) => d.moneyIn))
  const maxOut = Math.max(0, ...daily.map((d) => d.moneyOut))

  if (maxIn === 0 && maxOut === 0) {
    return <p className="py-10 text-center text-muted">No money moved in this period.</p>
  }

  // The baseline sits where the two extents meet, so a rupee is the same height above and below it.
  const upShare = (maxIn / (maxIn + maxOut)) * 100
  const day = active === null ? null : daily[active]

  // Keyboard users get the same readout as the pointer: arrow keys move between days.
  function onKeyDown(e: KeyboardEvent) {
    const last = daily.length - 1
    const current = active ?? last
    const next = { ArrowLeft: current - 1, ArrowRight: current + 1, Home: 0, End: last }[e.key]
    if (next === undefined) return
    e.preventDefault()
    setActive(Math.min(last, Math.max(0, next)))
  }

  return (
    <div>
      <ul className="flex flex-wrap gap-x-6 gap-y-1 text-sm" aria-label="Totals">
        <LegendItem colour="bg-series-in" label="Money in" amount={totalIn} />
        <LegendItem colour="bg-series-out" label="Money out" amount={totalOut} />
      </ul>

      <div className="relative mt-4 flex gap-2">
        {/* y-axis: the two extremes and zero, each placed at its own height. A label too close to zero to fit is
            dropped rather than overlapped; the legend and the table still carry that value. */}
        <div className="relative w-12 text-right text-xs tabular-nums text-muted" aria-hidden="true">
          {upShare >= 12 && <AxisLabel top={0}>{formatRupeesCompact(maxIn)}</AxisLabel>}
          <AxisLabel top={upShare}>₹0</AxisLabel>
          {100 - upShare >= 12 && <AxisLabel top={100}>{formatRupeesCompact(maxOut)}</AxisLabel>}
        </div>

        <div
          role="group"
          tabIndex={0}
          aria-label="Daily money in and out. Use the left and right arrow keys to read each day."
          aria-describedby={tableId}
          onKeyDown={onKeyDown}
          onFocus={() => setActive((a) => a ?? daily.length - 1)}
          onBlur={() => setActive(null)}
          onPointerLeave={() => setActive(null)}
          className="relative flex h-48 flex-1 rounded-control"
        >
          {/* hairline gridlines: top extreme, baseline, bottom extreme */}
          <div className="pointer-events-none absolute inset-x-0 top-0 border-t border-line" />
          <div className="pointer-events-none absolute inset-x-0 border-t border-control" style={{ top: `${upShare}%` }} />
          <div className="pointer-events-none absolute inset-x-0 bottom-0 border-t border-line" />

          {daily.map((d, i) => (
            <div
              key={d.date}
              onPointerMove={() => setActive(i)}
              className={`relative flex flex-1 flex-col items-center ${active === i ? 'bg-canvas' : ''}`}
            >
              <div className="flex w-full justify-center items-end" style={{ height: `${upShare}%` }}>
                <div
                  className="w-3/5 max-w-6 rounded-t bg-series-in"
                  style={{ height: maxIn ? `${(d.moneyIn / maxIn) * 100}%` : 0 }}
                />
              </div>
              <div className="flex w-full flex-1 justify-center items-start">
                <div
                  className="w-3/5 max-w-6 rounded-b bg-series-out"
                  style={{ height: maxOut ? `${(d.moneyOut / maxOut) * 100}%` : 0 }}
                />
              </div>
            </div>
          ))}

          {day && active !== null && (
            <div
              className="pointer-events-none absolute -top-2 z-10 w-44 -translate-y-full rounded-control bg-surface p-3 text-sm shadow-card"
              style={{ left: `clamp(0px, calc(${((active + 0.5) / daily.length) * 100}% - 5.5rem), calc(100% - 11rem))` }}
            >
              <p className="text-muted">{formatDay(day.date)}</p>
              <TooltipRow colour="bg-series-in" label="In" amount={day.moneyIn} />
              <TooltipRow colour="bg-series-out" label="Out" amount={day.moneyOut} />
            </div>
          )}
        </div>
      </div>

      {/* polite live region: screen readers hear the day the arrow keys moved to */}
      <p className="sr-only" aria-live="polite">
        {day ? `${formatDay(day.date)}: in ${formatRupees(day.moneyIn)}, out ${formatRupees(day.moneyOut)}` : ''}
      </p>

      <div className="mt-2 ml-14 flex justify-between text-xs text-muted" aria-hidden="true">
        <span>{formatDay(daily[0].date)}</span>
        <span>{formatDay(daily[daily.length - 1].date)}</span>
      </div>

      <details className="mt-4 text-sm">
        <summary className="cursor-pointer text-accent underline underline-offset-2">Show as table</summary>
        <table id={tableId} className="mt-2 w-full tabular-nums">
          <caption className="sr-only">Money in and out per day</caption>
          <thead className="text-left text-muted">
            <tr>
              <th className="py-1 font-medium">Day</th>
              <th className="py-1 text-right font-medium">In</th>
              <th className="py-1 text-right font-medium">Out</th>
            </tr>
          </thead>
          <tbody>
            {daily.map((d) => (
              <tr key={d.date} className="border-t border-line">
                <td className="py-1">{formatDay(d.date)}</td>
                <td className="py-1 text-right">{formatRupees(d.moneyIn)}</td>
                <td className="py-1 text-right">{formatRupees(d.moneyOut)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </div>
  )
}

function AxisLabel({ top, children }: { top: number; children: string }) {
  // Centred on its gridline: -50% of its own height.
  return (
    <span className="absolute right-0 -translate-y-1/2 leading-none" style={{ top: `${top}%` }}>
      {children}
    </span>
  )
}

function LegendItem({ colour, label, amount }: { colour: string; label: string; amount: number }) {
  return (
    <li className="flex items-center gap-2">
      <span className={`size-3 rounded-sm ${colour}`} aria-hidden="true" />
      <span className="text-muted">{label}</span>
      <span className="font-medium tabular-nums text-ink">{formatRupees(amount)}</span>
    </li>
  )
}

function TooltipRow({ colour, label, amount }: { colour: string; label: string; amount: number }) {
  return (
    <p className="mt-1 flex items-center gap-2">
      <span className={`h-0.5 w-3 ${colour}`} aria-hidden="true" />
      <span className="font-medium tabular-nums text-ink">{formatRupees(amount)}</span>
      <span className="text-muted">{label}</span>
    </p>
  )
}
