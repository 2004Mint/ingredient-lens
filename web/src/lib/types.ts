/**
 * 前后端共用的核心数据结构（前端视角，字段与 /api/analyze 的返回一致）。
 *
 * 只声明「前端确实依赖」的字段，其余用索引签名保留透传，避免接口新增字段时
 * 到处改类型。真正参与展示判断的字段（结论、风险、功效、宣称）都给明类型。
 */

export interface Profile {
  skin?: string
  sensitive?: boolean
  pregnant?: boolean
  [key: string]: unknown
}

export interface Verdict {
  level?: string
  headline?: string
  summary?: string
}

export interface RiskFlag {
  level: string
  type: string
  message?: string
  basis?: string
  ingredients?: string[]
  details?: Array<{ name: string; note: string }>
}

export interface Active {
  name: string
  index: number
  tier: string
  cat?: string
  comment?: string
  role?: string
  [key: string]: unknown
}

export interface SequenceItem {
  name: string
  index?: number
  known?: boolean
  role?: string
  cat?: string
  tier?: string
  ai?: boolean
  [key: string]: unknown
}

export interface ClaimMatch {
  name: string
  index: number
  position: number
  tier?: string
  role?: string
  cat?: string
  why?: string
  conceptAdded?: boolean
}

export interface ClaimResult {
  id: string
  label: string
  question?: string
  rule?: string
  ruleId?: string
  status: 'supported' | 'concept' | 'absent' | 'unverified' | string
  statusText: string
  summary: string
  matched: ClaimMatch[]
  unknownCount?: number
}

export interface AnalysisReport {
  ok?: boolean
  total?: number
  matched?: number
  unknownCount?: number
  truncated?: boolean
  verdict?: Verdict
  flags?: RiskFlag[]
  actives?: Active[]
  ladder?: SequenceItem[]
  sequence?: SequenceItem[]
  claims?: ClaimResult[]
  insights?: string[]
  profile?: Profile
  researched?: unknown[]
  unknown?: string[]
  unresolved?: string[]
  researchQueued?: number
  researchRunning?: number
  researchFailed?: number
  researchFailedReason?: string
  researchReview?: number
  researchDone?: number
  researchEnabled?: boolean
  [key: string]: any
}

export interface ReportViewState {
  level: string
  label: string
  cls: string
  headline: string
  summary: string
  unrecognized: boolean
  lowCoverage: boolean
  total: number
  matched: number
}

export interface ReportDelta {
  tone: 'up' | 'down' | 'same'
  title: string
  detail: string
}

export interface ReportMeta {
  id?: string
  createdAt?: string
  revisedAt?: string | null
  productName?: string
  ruleVersion?: string
  [key: string]: unknown
}

export interface HistoryEntry {
  id: string
  productName?: string
  createdAt?: string
  revisedAt?: string | null
  level?: string
  headline?: string
  matched?: number
  total?: number
  profile?: Profile
  text?: string
  report?: AnalysisReport
  meta?: ReportMeta
  fromShare?: boolean
  [key: string]: unknown
}

export interface InputIssue {
  level: 'warn' | 'info'
  text: string
  action: string | null
  actionLabel?: string
}

export interface ApiErrorBody {
  error?: string
}
