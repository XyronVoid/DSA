import { defineConfig, loadEnv, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'

const GOOGLE_ADS =
  'https://*.googlesyndication.com https://*.doubleclick.net https://*.google.com https://*.gstatic.com https://*.googleadservices.com https://*.adtrafficquality.google'

/**
 * Locks the built page down to its own files. Ad hosts are let in only when an AdSense id is
 * configured, and the same id is written to ads.txt, which AdSense requires on the live site.
 */
function hardening(client: string): Plugin {
  const ads = /^ca-pub-\d{10,20}$/.test(client)
  const csp = [
    "default-src 'self'",
    ads ? `script-src 'self' 'unsafe-inline' ${GOOGLE_ADS}` : "script-src 'self'",
    ads ? "style-src 'self' 'unsafe-inline'" : "style-src 'self'",
    ads ? "img-src 'self' data: https:" : "img-src 'self' data:",
    "font-src 'self'",
    ads ? `connect-src 'self' ${GOOGLE_ADS}` : "connect-src 'self'",
    ads ? `frame-src ${GOOGLE_ADS}` : "frame-src 'none'",
    "manifest-src 'self'",
    "worker-src 'self'",
    "object-src 'none'",
    "base-uri 'none'",
    "form-action 'none'",
  ].join('; ')
  return {
    name: 'teer-hardening',
    apply: 'build',
    transformIndexHtml: (html) =>
      html.replace('<meta charset="UTF-8" />', `<meta charset="UTF-8" />\n    <meta http-equiv="Content-Security-Policy" content="${csp}" />`),
    generateBundle() {
      if (ads) {
        this.emitFile({
          type: 'asset',
          fileName: 'ads.txt',
          source: `google.com, ${client.replace('ca-', '')}, DIRECT, f08c47fec0942fa0\n`,
        })
      }
    },
  }
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  return {
    plugins: [react(), hardening(env.VITE_ADSENSE_CLIENT ?? '')],
    // Nothing is inlined as a data: URL, so the content policy can stay at 'self' only.
    // The target keeps the code readable by the WebView on older Android phones (Chrome 87, 2020).
    build: { sourcemap: false, assetsInlineLimit: 0, target: ['chrome87', 'safari14'] },
    // A production build must not reload the dev page mid-game.
    server: { port: 5184, host: true, watch: { ignored: ['**/dist/**', '**/android/**', '**/release/**'] } },
  }
})
