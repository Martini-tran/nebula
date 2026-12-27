/**
 * 七牛云测试域名（HTTP）同源 HTTPS 代理透明转换工具（临时过渡方案）：
 * 1. 在 HTTPS 站点（https://scribe.orccode.com）展示时，将 http://tqp8dtnr0.hd-bkt.clouddn.com/...
 *    自动改写为同源 /qiniu-media/...，绕过浏览器 Mixed Content 自动升级与证书校验失败；
 * 2. 在向后端提交保存数据时，将 /qiniu-media/... 自动还原为原始七牛测试域名，保证数据库不被代理路径污染；
 * 3. 待域名完成备案并绑定正式 HTTPS 域名后，可直接移除本文件与 Nginx /qiniu-media/ 规则。
 */

const QINIU_TEST_ORIGIN = 'http://tqp8dtnr0.hd-bkt.clouddn.com'
const QINIU_PROXY_PREFIX = '/qiniu-media'

const isHttpsRuntime = (): boolean =>
  typeof window !== 'undefined' && window.location.protocol === 'https:'

/** 单条 URL 展示改写：HTTPS 环境下将七牛测试域名转为同源代理路径 */
export const toDisplayMediaUrl = (url: string): string => {
  if (!isHttpsRuntime()) return url
  if (url.startsWith(`${QINIU_TEST_ORIGIN}/`)) {
    return `${QINIU_PROXY_PREFIX}${url.slice(QINIU_TEST_ORIGIN.length)}`
  }
  return url
}

/** 单条 URL 落库还原：避免把前端同源代理路径写回数据库 */
export const toCanonicalMediaUrl = (url: string): string => {
  if (url.startsWith(`${QINIU_PROXY_PREFIX}/`)) {
    return `${QINIU_TEST_ORIGIN}${url.slice(QINIU_PROXY_PREFIX.length)}`
  }
  if (typeof window !== 'undefined') {
    const absPrefix = `${window.location.origin}${QINIU_PROXY_PREFIX}/`
    if (url.startsWith(absPrefix)) {
      return `${QINIU_TEST_ORIGIN}/${url.slice(absPrefix.length)}`
    }
  }
  return url
}

const transformStrings = (value: unknown, fn: (s: string) => string): unknown => {
  if (typeof value === 'string') {
    return fn(value)
  }
  if (Array.isArray(value)) {
    return value.map((item) => transformStrings(item, fn))
  }
  if (
    value
    && typeof value === 'object'
    && !(value instanceof FormData)
    && !(value instanceof Blob)
    && !(value instanceof ArrayBuffer)
  ) {
    const record = value as Record<string, unknown>
    const out: Record<string, unknown> = {}
    for (const [k, v] of Object.entries(record)) {
      out[k] = transformStrings(v, fn)
    }
    return out
  }
  return value
}

/** 响应数据递归改写（仅 HTTPS 页面生效） */
export const rewriteQiniuForDisplay = <T>(value: T): T => {
  if (!isHttpsRuntime()) return value
  return transformStrings(value, toDisplayMediaUrl) as T
}

/** 提交载荷递归还原（保持数据库原样保存七牛链接） */
export const restoreQiniuForPersist = <T>(value: T): T => {
  if (value == null || value instanceof FormData || value instanceof Blob) {
    return value
  }
  return transformStrings(value, toCanonicalMediaUrl) as T
}
