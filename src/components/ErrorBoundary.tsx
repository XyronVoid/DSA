import { Component, type ReactNode } from 'react'
import { restart } from '../nav'

/** Last line of defence: a crash shows a way back instead of a blank screen. */
export class ErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false }

  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <div className="crash">
        <span className="kicker">Unexpected Error</span>
        <h2>Something went wrong</h2>
        <p>Your progress has been saved. Please reload to continue.</p>
        <button className="btn primary" onClick={restart}>
          Reload
        </button>
      </div>
    )
  }
}
