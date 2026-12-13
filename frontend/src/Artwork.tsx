import { useEffect, useRef } from 'react'
import { CodeXml, Asterisk } from 'lucide-react'

type Point = [number, number, number]
const { sin, cos, PI, hypot } = Math
const tau = PI * 2

// Project a trefoil tube into a depth-sorted mesh. Drawing only on resize keeps the sign-in screen idle.
function draw(canvas: HTMLCanvasElement) {
  const ctx = canvas.getContext('2d')
  if (!ctx) return
  const width = canvas.clientWidth
  if (!width) return
  const size = Math.round(width * Math.min(2, window.devicePixelRatio || 1))
  canvas.width = canvas.height = size
  ctx.setTransform(size / 720, 0, 0, size / 720, size / 2, size / 2)
  const point = (t: number): Point => [
    74 * (sin(t) + 2 * sin(2 * t)),
    74 * (cos(t) - 2 * cos(2 * t)) + 22,
    93 * sin(3 * t),
  ]
  const section = (t: number) => {
    const [x, y, z] = point(t)
    const [dx, dy, dz] = point(t + 0.001)
    const a = Math.atan2(dy - y, dx - x),
      b = Math.atan2(dz - z, hypot(dx - x, dy - y))
    const ring = []
    for (let j = 0; j <= 44; j++) {
      const u = (PI * j) / 44
      const r = 46 + 4 * cos(3 * t)
      ring.push([
        x - r * (sin(a) * cos(u) + cos(a) * sin(b) * sin(u)),
        y + r * (cos(a) * cos(u) - sin(a) * sin(b) * sin(u)),
        z + r * cos(b) * sin(u),
      ] as Point)
    }
    return ring
  }
  ctx.rotate(-0.23)
  const strips = []
  let prev = section(0)
  for (let i = 1; i <= 400; i++) {
    const next = section((i * tau) / 400)
    strips.push({ prev, next, z: prev[22][2], i })
    prev = next
  }
  ctx.lineJoin = 'round'
  for (const { prev, next, z, i } of strips.sort((a, b) => a.z - b.z)) {
    const depth = (z + 100) / 242
    const hue = 210 - 49 * depth + 8 * sin((i * tau) / 400)
    for (let j = 0; j < 44; j++) {
      const light = (0.32 + 0.68 * depth) * (0.42 + 0.58 * sin((PI * (j + 1)) / 46))
      const l = light * (1 + 0.3 * cos(j * 0.27 + i * 0.02))
      ctx.beginPath()
      for (const p of [prev[j], next[j], next[j + 1], prev[j + 1]]) ctx.lineTo(p[0], p[1])
      ctx.closePath()
      ctx.fillStyle = 'hsl(' + hue + ' 57% ' + (5 + 18 * l) + '%)'
      ctx.fill()
      ctx.lineWidth = 0.65
      ctx.strokeStyle = 'hsla(' + hue + ',75%,68%,' + (0.09 + 0.31 * light) + ')'
      ctx.stroke()
      ctx.beginPath()
      ctx.moveTo(prev[j][0], prev[j][1])
      ctx.lineTo(next[j][0], next[j][1])
      ctx.lineWidth = j % 5 === 0 ? 1.3 : 0.9
      ctx.strokeStyle = 'hsla(' + hue + ',88%,' + (38 + 40 * l) + '%,' + (0.12 + 0.78 * l) + ')'
      ctx.stroke()
    }
  }
}

export function Artwork() {
  const ref = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    const canvas = ref.current!
    const observer = new ResizeObserver(() => draw(canvas))
    observer.observe(canvas)
    return () => observer.disconnect()
  }, [])
  return (
    <div className="art" aria-hidden="true">
      <svg className="orbits" viewBox="0 0 720 720" fill="none">
        <circle cx="360" cy="360" r="304" stroke="currentColor" strokeOpacity=".19" />
        <circle cx="360" cy="360" r="320" stroke="currentColor" strokeOpacity=".24" strokeDasharray="1 7" />
        <path d="M20 360H700M360 20V700" stroke="currentColor" strokeDasharray="4 9" opacity=".23" />
        {[0, 1, 2, 3].map((i) => (
          <g key={i} transform={'rotate(' + i * 90 + ' 360 360)'}>
            <path d="M353 56h14M360 49v14" stroke="currentColor" opacity=".65" />
            <circle cx="600" cy="173" r="3" fill="currentColor" />
            <circle cx="600" cy="173" r="9" stroke="currentColor" opacity=".3" />
          </g>
        ))}
      </svg>
      <canvas ref={ref} />
      <div className="satellite codex">
        <CodeXml size={18} />
        Codex
      </div>
      <div className="satellite claude">
        <Asterisk size={21} strokeWidth={3} />
        Claude Code
      </div>
    </div>
  )
}
