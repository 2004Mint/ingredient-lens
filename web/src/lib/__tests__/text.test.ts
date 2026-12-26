import { describe, expect, it } from 'vitest'
import {
  cleanToken,
  ingredientTokens,
  inspectInput,
  profileLabel,
  splitByWhitespace,
  splitIngredients
} from '../text'

describe('text：成分表切分与输入体检', () => {
  it('保护 1,2-戊二醇 这类数字间的逗号', () => {
    const tokens = splitIngredients('水、1,2-戊二醇、烟酰胺')
    expect(tokens).toEqual(['水', '1,2-戊二醇', '烟酰胺'])
  })

  it('去掉包装上的引导语、编号和百分数', () => {
    expect(ingredientTokens('成分表：1. 水 99%、2. 甘油')).toEqual(['水', '甘油'])
    expect(cleanToken('其他微量成分：烟酰胺')).toBe('烟酰胺')
  })

  it('示例配方切成 14 个成分', () => {
    const text =
      '水、甘油、丙二醇、丁二醇、1,2-戊二醇、透明质酸钠、泛醇、卡波姆、氢氧化钠、苯氧乙醇、羟苯甲酯、烟酰胺、香精、柠檬烯'
    expect(ingredientTokens(text)).toHaveLength(14)
  })

  it('空格分隔的 OCR 文本给出修复建议', () => {
    const raw = '水 甘油 烟酰胺 苯氧乙醇'
    const tokens = ingredientTokens(raw)
    const issue = inspectInput(raw, tokens)
    expect(issue?.action).toBe('space')
    expect(splitByWhitespace(raw)).toBe('水、甘油、烟酰胺、苯氧乙醇')
  })

  it('没有分隔符的长文本提示格式问题', () => {
    const raw = '水甘油烟酰胺苯氧乙醇羟苯甲酯'
    const issue = inspectInput(raw, ingredientTokens(raw))
    expect(issue?.level).toBe('warn')
    expect(issue?.action).toBeNull()
  })

  it('空输入不提示，正常示例不提示', () => {
    expect(inspectInput('', [])).toBeNull()
    expect(inspectInput('水、甘油、烟酰胺', ['水', '甘油', '烟酰胺'])).toBeNull()
  })

  it('档案标签按当前档案拼接', () => {
    expect(profileLabel({ skin: 'oily', sensitive: true, pregnant: false })).toBe('油性 · 敏感肌')
    expect(profileLabel({ skin: 'dry', sensitive: false, pregnant: true })).toBe('干性 · 孕期/备孕')
    expect(profileLabel({})).toBe('未填肤质')
  })
})
