/** Classes that make a router <Link> look like a Button: navigation stays a link (right-click, open in new tab). */
export function linkButtonClass(variant: 'primary' | 'secondary'): string {
  const base = 'inline-flex items-center rounded-control px-4 py-2 text-sm font-medium transition-colors duration-150'
  return variant === 'primary'
    ? `${base} bg-accent text-white hover:bg-accent-hover`
    : `${base} border border-control bg-surface text-ink hover:bg-neutral-tint`
}
