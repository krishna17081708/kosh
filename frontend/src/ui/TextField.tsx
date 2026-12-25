import { useId, type InputHTMLAttributes, type Ref } from 'react'

interface TextFieldProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string
  hint?: string
  error?: string
  ref?: Ref<HTMLInputElement> // React 19: ref is a normal prop, no forwardRef needed
}

/**
 * A labelled input. Accessibility is wired here once, so every form gets it:
 * the <label> is tied to the input (htmlFor/id), the hint and error are announced with it (aria-describedby),
 * and an error also sets aria-invalid, so a screen reader says "invalid entry" and reads the message.
 */
export function TextField({ label, hint, error, id, className = '', ...input }: TextFieldProps) {
  const generated = useId()
  const inputId = id ?? generated
  const hintId = hint ? `${inputId}-hint` : undefined
  const errorId = error ? `${inputId}-error` : undefined

  return (
    <div className={className}>
      <label htmlFor={inputId} className="block text-sm font-medium text-ink">
        {label}
      </label>
      {hint && (
        <p id={hintId} className="mt-0.5 text-sm text-muted">
          {hint}
        </p>
      )}
      <input
        id={inputId}
        aria-invalid={error ? true : undefined}
        aria-describedby={[hintId, errorId].filter(Boolean).join(' ') || undefined}
        className={`mt-1.5 block w-full rounded-control border bg-surface px-3 py-2 text-base text-ink placeholder:text-muted
          ${error ? 'border-danger' : 'border-control'} disabled:bg-neutral-tint`}
        {...input}
      />
      {error && (
        <p id={errorId} className="mt-1.5 text-sm text-danger">
          {error}
        </p>
      )}
    </div>
  )
}
