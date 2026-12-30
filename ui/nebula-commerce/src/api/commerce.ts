import { http, unwrap } from './http'

export interface EcomProduct {
  id?: string | number
  brandId?: string | number
  skuCode?: string
  name: string
  category: string
  targetAudience?: string
  painPointsJson?: string
  sellingPointsJson?: string
  priceOffer?: string
  specsJson?: string
  primaryAssetId?: string | number
  primaryImageUrl?: string
  status?: string
}

export interface EcomProductAsset {
  id?: string | number
  productId?: string | number
  assetRole: string
  label?: string
  imageUrl: string
  isPrimary?: number
}

export interface EcomFormulaTemplate {
  id?: string | number
  code: string
  name: string
  category: string
  style: string
  targetDurationSec: number
  aspectRatio: string
  description?: string
  slotsJson: string
  usageCount?: number
}

export interface EcomPromptTemplate {
  id: string | number
  promptCode: string
  name: string
  role: string
  content: string
  variables?: string
  remark?: string
  stage: string
  category: string
  style: string
  modelFamily: string
  tags?: string
  negativePrompt?: string
  activeVersion: number
  adoptedCount: number
  rejectedCount: number
  refineCount: number
}

export interface PromptRenderResult {
  promptCode: string
  name: string
  versionNo: number
  renderedPrompt: string
  negativePrompt?: string
  missingVariables: string[]
}

export interface ComplianceIssue {
  ruleId?: string | number
  shotSeq?: number
  pattern: string
  severity: 'block' | 'warn'
  reason?: string
  safeAlternative?: string
}

export interface ComplianceCheckResult {
  passed: boolean
  status: string
  blockCount: number
  warnCount: number
  issues: ComplianceIssue[]
}

export interface EcomProject {
  id?: string | number
  productId: string | number
  title: string
  platform: string
  aspectRatio?: string
  targetDurationSec?: number
  formulaCode?: string
  style?: string
  complianceStatus?: string
  stage?: string
}

export interface EcomStoryboardShot {
  id?: string | number
  projectId?: string | number
  seqNo: number
  shotRole: string
  durationSec: number
  shotSize: string
  cameraAngle: string
  cameraMove: string
  productAssetId?: string | number
  voiceoverText?: string
  onScreenText?: string
  visualAction?: string
  imagePrompt?: string
  videoPrompt?: string
  selectedImageUrl?: string
  selectedVideoUrl?: string
  qcStatus?: string
  complianceFlagsJson?: string
}

export const commerceApi = {
  // Products
  listProducts: (params?: { category?: string; keyword?: string }) =>
    unwrap<EcomProduct[]>(http.get('/products', { params })),
  createProduct: (payload: EcomProduct) => unwrap<EcomProduct>(http.post('/products', payload)),
  updateProduct: (id: string | number, payload: EcomProduct) =>
    unwrap<EcomProduct>(http.put(`/products/${id}`, payload)),
  deleteProduct: (id: string | number) => unwrap<void>(http.delete(`/products/${id}`)),
  listProductAssets: (productId: string | number) =>
    unwrap<EcomProductAsset[]>(http.get(`/products/${productId}/assets`)),
  addProductAsset: (productId: string | number, payload: EcomProductAsset) =>
    unwrap<EcomProductAsset>(http.post(`/products/${productId}/assets`, payload)),
  setPrimaryAsset: (productId: string | number, assetId: string | number) =>
    unwrap<EcomProduct>(http.put(`/products/${productId}/assets/${assetId}/primary`)),

  // Formulas & Prompts
  listFormulas: (params?: { category?: string; style?: string }) =>
    unwrap<EcomFormulaTemplate[]>(http.get('/templates/formulas', { params })),
  listPrompts: (params?: { stage?: string; category?: string; style?: string }) =>
    unwrap<EcomPromptTemplate[]>(http.get('/templates/prompts', { params })),
  renderPrompt: (payload: { promptCode: string; variables: Record<string, string> }) =>
    unwrap<PromptRenderResult>(http.post('/templates/prompts/render', payload)),

  // Compliance
  checkComplianceText: (payload: { text: string; platform: string; category: string }) =>
    unwrap<ComplianceCheckResult>(http.post('/compliance/check', payload)),
  checkProjectCompliance: (projectId: string | number) =>
    unwrap<ComplianceCheckResult>(http.post(`/compliance/projects/${projectId}/check`)),

  // Projects & Shots
  listProjects: () => unwrap<EcomProject[]>(http.get('/projects')),
  createProject: (payload: EcomProject) => unwrap<EcomProject>(http.post('/projects', payload)),
  listShots: (projectId: string | number) =>
    unwrap<EcomStoryboardShot[]>(http.get(`/projects/${projectId}/shots`)),
  applyFormula: (projectId: string | number, payload: { formulaCode: string; overwrite?: boolean }) =>
    unwrap<EcomStoryboardShot[]>(http.post(`/projects/${projectId}/apply-formula`, payload)),
  saveShots: (projectId: string | number, shots: EcomStoryboardShot[]) =>
    unwrap<EcomStoryboardShot[]>(http.put(`/projects/${projectId}/shots`, shots)),
}
