import type { CSSProperties } from 'react'

/** The app's logo, as on the launcher icon: the gold-headed bent arrow with two more arrows beside it. */
export function Mark({ className, style }: { className?: string; style?: CSSProperties }) {
  return (
    <svg className={className} style={style} viewBox="60 40 376 412" aria-hidden>
      <path d="M140 372V256h116V140h74" />
      <path className="tip" d="M412 140l-90-62v124z" />
      <path d="M140 186V150" />
      <path className="head" d="M140 64l-58 90h116z" />
      <path d="M372 244V372H292" />
      <path className="head" d="M206 372l86-58v116z" />
    </svg>
  )
}
