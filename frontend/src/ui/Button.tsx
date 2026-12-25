import type { ButtonHTMLAttributes, Ref } from 'react'

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  ref?: Ref<HTMLButtonElement> // React 19: ref is an ordinary prop, so focus can be moved to a button
  variant?: 'primary' | 'secondary'
  /** While true the button is disabled (no double submit) and shows loadingText. */
  loading?: boolean
  loadingText?: string
}

const styles = {
  primary: 'bg-accent text-white hover:bg-accent-hover disabled:bg-accent/60',
  secondary: 'bg-surface text-ink border border-control hover:bg-neutral-tint disabled:text-muted',
}

export function Button({
  variant = 'primary',
  loading = false,
  loadingText,
  disabled,
  children,
  className = '',
  type = 'button',
  ...rest
}: ButtonProps) {
  return (
    <button
      type={type}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      className={`inline-flex items-center justify-center rounded-control px-4 py-2 text-sm font-medium
        transition-colors duration-150 disabled:cursor-not-allowed ${styles[variant]} ${className}`}
      {...rest}
    >
      {loading && loadingText ? loadingText : children}
    </button>
  )
}
