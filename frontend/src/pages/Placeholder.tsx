/** Temporary page body until the real screen is built in a later step of milestone 8 or 9. */
export function Placeholder({ title, arrives }: { title: string; arrives: string }) {
  return (
    <section>
      <h1 className="text-2xl font-semibold text-ink">{title}</h1>
      <p className="mt-2 text-muted">This screen arrives in {arrives}.</p>
    </section>
  )
}
