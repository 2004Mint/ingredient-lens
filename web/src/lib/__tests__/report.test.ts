import { describe, expect, it } from 'vitest'
import { buildDelta, buildReportText, reportView, riskFacts } from '../report'
import type { AnalysisReport } from '../types'

function report(partial: Partial<AnalysisReport> = {}): AnalysisReport {
  return {
    total: 4,
    matched: 4,
    verdict: { level: 'good', headline: '这份配方对你没有明显风险', summary: '按你填的档案，没有需要回避的成分。' },
    flags: [],
    actives: [],
    profile: { skin: 'oily', sensitive: true, pregnant: false },
    ...partial
  }
}

describe('reportView：结论可信度保护', () => {
  it('全部未识别时显示未能解读，而不是绿色的可以放心', () => {
    const view = reportView(report({ matched: 0, verdict: { level: 'good', headline: '…' } }))
    expect(view.level).toBe('unknown')
    expect(view.unrecognized).toBe(true)
    expect(view.label).toBe('未能解读')
  })

  it('识别率不足一半时，good 被降级成信息不足', () => {
    const view = reportView(report({ total: 10, matched: 3 }))
    expect(view.level).toBe('insufficient')
    expect(view.label).toBe('信息不足')
    expect(view.lowCoverage).toBe(true)
  })

  it('有真正风险时不被覆盖率降级覆盖', () => {
    const view = reportView(report({ total: 10, matched: 3, verdict: { level: 'avoid', headline: '有成分建议避开' } }))
    expect(view.level).toBe('avoid')
    expect(view.label).toBe('建议避开')
    expect(view.lowCoverage).toBe(true)
  })

  it('识别足够时直接使用规则结论', () => {
    const view = reportView(report())
    expect(view.level).toBe('good')
    expect(view.unrecognized).toBe(false)
    expect(view.lowCoverage).toBe(false)
  })
})

describe('报告差异与复制文本', () => {
  const base = report({
    flags: [
      { level: 'medium', type: '敏感肌', message: '敏感肌需留意', ingredients: ['香精'] },
      { level: 'info', type: '法规', message: '限量' }
    ]
  })

  it('风险成分按名字去重，info 不计入风险数', () => {
    const facts = riskFacts(base)
    expect(facts.count).toBe(1)
    expect([...facts.names]).toEqual(['香精'])
  })

  it('换档案后风险增加会给出可读的变化说明', () => {
    const next = report({
      ...base,
      verdict: { level: 'avoid', headline: '有成分建议避开' },
      flags: [
        { level: 'high', type: '孕期', message: '孕期建议避开', ingredients: ['视黄醇'] },
        ...base.flags!
      ]
    })
    const delta = buildDelta(base, next)
    expect(delta).not.toBeNull()
    expect(delta?.detail).toContain('风险成分 1 → 2 个')
    expect(delta?.detail).toContain('视黄醇')
    expect(delta?.title).toContain('结论变为')
  })

  it('同一报告不产生 delta', () => {
    expect(buildDelta(base, base)).toBeNull()
  })

  it('复制文本包含结论、风险与免责声明', () => {
    const text = buildReportText(base, { productName: '测试瓶', id: 'CK-TEST', ruleVersion: '2026.10' })
    expect(text).toContain('测试瓶')
    expect(text).toContain('敏感肌需留意')
    expect(text).toContain('成分镜')
    expect(text).toContain('不构成医疗或用药建议')
  })
})
