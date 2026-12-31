/**
 * 写作台 MCP 能力目录与说明页类型定义，与后端 ScribeMcpCatalogVO 字段一一对应。
 */

export type McpToolKind = 'read' | 'add' | 'change'

export type McpProfile = 'full' | 'writing' | 'drama'

export interface McpSchemaProperty {
  type?: string
  description?: string
  enum?: string[]
  pattern?: string
  minimum?: number
  maximum?: number
}

export interface McpInputSchema {
  type?: string
  properties?: Record<string, McpSchemaProperty>
  required?: string[]
  additionalProperties?: boolean
}

export interface McpToolMeta {
  name: string
  title: string
  kind: McpToolKind
  kindLabel: string
  plannedScope: string
  description: string
  safetyNote?: string | null
  destructiveHint?: boolean
  openWorldHint?: boolean
  inputSchema: McpInputSchema
}

export interface McpToolGroup {
  groupId: string
  groupName: string
  description: string
  tools: McpToolMeta[]
}

export interface McpCatalog {
  serverName: string
  serverVersion: string
  profile?: McpProfile
  endpointPath: string
  transport: string
  scopeEnforced: boolean
  authSummary: string
  instructions: string
  totalTools: number
  groups: McpToolGroup[]
}
