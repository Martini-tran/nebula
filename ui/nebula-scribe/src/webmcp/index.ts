export {
  clearWebMcpLogs,
  detectWebMcpSurface,
  invokeWebMcpToolLocally,
  notifyWebMcpRouteSettling,
  registerWebMcpTool,
  setWebMcpEnabled,
  useWebMcpState,
  webMcpErr,
  webMcpOk,
} from './registry'
export { useGlobalScribeWebMcp } from './globalTools'
export { useWebMcpTool, useWebMcpTools } from '../composables/useWebMcpTool'
export type * from '../types/webmcp'
