interface Particle {
  x: number
  y: number
  vx: number
  vy: number
  age: number
  life: number
  size: number
  color: string
  rot: number
  spin: number
  confetti: boolean
}

/** Particles in CSS pixels, drawn on top of the board. */
export class Fx {
  private ps: Particle[] = []

  clear() {
    this.ps.length = 0
  }

  sparks(x: number, y: number, color: string, n: number) {
    for (let i = 0; i < n; i++) {
      const a = Math.random() * Math.PI * 2
      const v = 60 + Math.random() * 220
      this.ps.push({
        x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v,
        age: 0, life: 0.3 + Math.random() * 0.3, size: 1.5 + Math.random() * 2.5,
        color, rot: 0, spin: 0, confetti: false,
      })
    }
  }

  confetti(w: number, h: number, colors: string[]) {
    for (let i = 0; i < 110; i++) {
      this.ps.push({
        x: w / 2 + (Math.random() - 0.5) * w * 0.5,
        y: h * 0.45,
        vx: (Math.random() - 0.5) * 620,
        vy: -220 - Math.random() * 520,
        age: 0, life: 1.4 + Math.random() * 1.1, size: 5 + Math.random() * 5,
        color: colors[i % colors.length],
        rot: Math.random() * Math.PI, spin: (Math.random() - 0.5) * 14, confetti: true,
      })
    }
  }

  /** Advances the particles; returns whether any are still alive. */
  step(dt: number): boolean {
    for (const p of this.ps) {
      p.age += dt
      if (p.confetti) {
        p.vy += 900 * dt
        p.vx *= 1 - 1.2 * dt
        p.rot += p.spin * dt
      } else {
        p.vx *= 1 - 5 * dt
        p.vy *= 1 - 5 * dt
      }
      p.x += p.vx * dt
      p.y += p.vy * dt
    }
    this.ps = this.ps.filter((p) => p.age < p.life)
    return this.ps.length > 0
  }

  draw(ctx: CanvasRenderingContext2D) {
    for (const p of this.ps) {
      ctx.globalAlpha = Math.min(1, (1 - p.age / p.life) * 2)
      ctx.fillStyle = p.color
      if (p.confetti) {
        ctx.save()
        ctx.translate(p.x, p.y)
        ctx.rotate(p.rot)
        ctx.fillRect(-p.size / 2, -p.size / 4, p.size, p.size / 2)
        ctx.restore()
      } else {
        ctx.beginPath()
        ctx.arc(p.x, p.y, p.size, 0, Math.PI * 2)
        ctx.fill()
      }
    }
    ctx.globalAlpha = 1
  }
}
