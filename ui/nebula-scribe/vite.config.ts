import { defineConfig, loadEnv, type Plugin } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'

/** 确保 public/ 下的 .md 与 .txt（如 mcp.md、llms.txt、skills/*.md）以 text/plain; charset=utf-8 直出（对齐 GitHub Raw），并禁用 dev 缓存避免浏览器命中旧 304 乱码 */
function utf8TextAssetsPlugin(): Plugin {
  const applyMiddleware = (middlewares: {
    use: (
      fn: (
        req: { url?: string; headers?: Record<string, string | string[] | undefined> },
        res: {
          setHeader: (k: string, v: string) => void
          writeHead: (...args: unknown[]) => unknown
        },
        next: () => void,
      ) => void,
    ) => void
  }) => {
    middlewares.use((req, res, next) => {
      const pathname = (req.url || '').split('?')[0] || ''
      if (pathname.endsWith('.md') || pathname.endsWith('.txt')) {
        if (req.headers) {
          delete req.headers['if-none-match']
          delete req.headers['if-modified-since']
        }
        res.setHeader('Content-Type', 'text/plain; charset=utf-8')
        res.setHeader('Cache-Control', 'no-store')
        const origWriteHead = res.writeHead.bind(res)
        res.writeHead = ((statusCode: number, ...rest: unknown[]) => {
          const last = rest[rest.length - 1]
          if (last && typeof last === 'object' && !Array.isArray(last)) {
            const headers = last as Record<string, unknown>
            for (const key of Object.keys(headers)) {
              if (key.toLowerCase() === 'content-type') {
                delete headers[key]
              }
            }
            headers['Content-Type'] = 'text/plain; charset=utf-8'
            headers['Cache-Control'] = 'no-store'
          } else {
            res.setHeader('Content-Type', 'text/plain; charset=utf-8')
            res.setHeader('Cache-Control', 'no-store')
          }
          return origWriteHead(statusCode, ...rest)
        }) as typeof res.writeHead
      }
      next()
    })
  }
  return {
    name: 'utf8-text-assets',
    configureServer(server) {
      applyMiddleware(server.middlewares)
    },
    configurePreviewServer(server) {
      applyMiddleware(server.middlewares)
    },
  }
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')

  return {
    plugins: [vue(), tailwindcss(), utf8TextAssetsPlugin()],
    server: {
      port: 28259,
      host: true,
      proxy: {
        // 网关默认端口 19000（见 nebula-service-gateway/application.yml），
        // 经 /scribe/** 路由到写作服务。可用 VITE_PROXY_TARGET 覆盖。
        '/api': {
          target: env.VITE_PROXY_TARGET || 'http://localhost:19000',
          changeOrigin: true,
          rewrite: (path) => path.replace(/^\/api/, ''),
        },
      },
    },
    build: {
      terserOptions: {},
    },
  }
})
