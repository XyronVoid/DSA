import type { CSSProperties } from 'react'

/** The app's logo: the bent arrow from the launcher icon. */
export function Mark({ className, style }: { className?: string; style?: CSSProperties }) {
  return (
    <svg className={className} style={style} viewBox="96 40 340 372" aria-hidden>
      <path d="M140 372V256h116V140h74" />
      <path className="tip" d="M412 140l-90-62v124z" />
    </svg>
  )
}
