import http from 'node:http'
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'

const MIME_MAP: Record<string, string> = {
  '.mp4': 'video/mp4',
  '.webm': 'video/webm',
  '.mov': 'video/quicktime',
  '.mp3': 'audio/mpeg',
  '.wav': 'audio/wav',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
}

/**
 * 仅监听 127.0.0.1 的本地 HTTP Range 流媒体服务（带单次会话随机 Token）
 * 解决桌面端预览数百 MB ~ GB 级本地视频时不能用 Base64 塞进 JS 内存的限制。
 */
export class LocalMediaStreamServer {
  private readonly token = crypto.randomBytes(16).toString('hex')
  private server: http.Server | null = null
  private port = 0

  async start(): Promise<number> {
    if (this.server) {
      return this.port
    }
    return new Promise((resolve, reject) => {
      const server = http.createServer((req, res) => {
        try {
          const url = new URL(req.url || '/', 'http://127.0.0.1')
          if (url.pathname !== '/stream' || url.searchParams.get('token') !== this.token) {
            res.writeHead(403)
            res.end('Forbidden')
            return
          }
          const filePath = url.searchParams.get('file')
          if (!filePath || !fs.existsSync(filePath) || !fs.statSync(filePath).isFile()) {
            res.writeHead(404)
            res.end('File Not Found')
            return
          }

          const stat = fs.statSync(filePath)
          const totalSize = stat.size
          const ext = path.extname(filePath).toLowerCase()
          const contentType = MIME_MAP[ext] || 'application/octet-stream'
          const range = req.headers.range

          if (range) {
            const parts = range.replace(/bytes=/, '').split('-')
            const start = parseInt(parts[0], 10)
            const end = parts[1] ? parseInt(parts[1], 10) : totalSize - 1
            const chunkSize = end - start + 1
            res.writeHead(206, {
              'Content-Range': `bytes ${start}-${end}/${totalSize}`,
              'Accept-Ranges': 'bytes',
              'Content-Length': chunkSize,
              'Content-Type': contentType,
            })
            fs.createReadStream(filePath, { start, end }).pipe(res)
          } else {
            res.writeHead(200, {
              'Content-Length': totalSize,
              'Content-Type': contentType,
              'Accept-Ranges': 'bytes',
            })
            fs.createReadStream(filePath).pipe(res)
          }
        } catch {
          res.writeHead(500)
          res.end('Stream Error')
        }
      })

      server.on('error', reject)
      server.listen(0, '127.0.0.1', () => {
        const addr = server.address()
        this.server = server
        this.port = typeof addr === 'object' && addr ? addr.port : 0
        resolve(this.port)
      })
    })
  }

  getPort(): number {
    return this.port
  }

  buildStreamUrl(filePath: string): string {
    return `http://127.0.0.1:${this.port}/stream?token=${this.token}&file=${encodeURIComponent(filePath)}`
  }

  stop(): void {
    if (this.server) {
      this.server.close()
      this.server = null
    }
  }
}
