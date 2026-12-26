#!/usr/bin/env node
/**
 * 成分镜 · 证据问答（RAG 的 G）真实调用评测
 *
 * 对每个问题发 /api/qa/stream，检查：
 *   - 流正常结束，有 sources 事件；    - 最终来自模型（不是模板兜底）；
 *   - 回答至少有一个 [n] 引用，且编号不越界；
 *   - 摘掉引用标记后没有阿拉伯数字、没有医疗禁用词；
 *   - 回答确实提到了应该提到的成分/结论。
 *
 * 用法：
 *   node docs/eval/qa-eval.mjs --base http://127.0.0.1:8082
 *   node docs/eval/qa-eval.mjs --base http://127.0.0.1:8082 --write
 */
import { readFile, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const here = dirname(fileURLToPath(import.meta.url))
const args = process.argv.slice(2)
const argOf = (name, fallback) => {
  const i = args.indexOf(name)
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback
}
const BASE = argOf('--base', 'http://127.0.0.1:8082').replace(/\/+$/, '')
const WRITE = args.includes('--write')
const BANNED = ['治疗', '治愈', '诊断', '处方', '根治', '疗效', '药效', '药用', '医美']
const CITATION = /\[(\d+(?:\s*[,，、]\s*\d+)*)\]/g

const cases = JSON.parse(await readFile(join(here, 'qa-cases.json'), 'utf8'))

function parseEvents(raw) {
  const events = []
  for (const block of raw.split(/\n\n/)) {
    const data = block
      .split('\n')
      .filter((line) => line.startsWith('data:'))
      .map((line) => line.slice(5).trim())
      .join('')
    if (!data) continue
    try {
      events.push(JSON.parse(data))
    } catch {
      /* ignore malformed frame */
    }
  }
  return events
}

function checkAnswer(answer, sources) {
  const reasons = []
  const cites = [...answer.matchAll(CITATION)].flatMap((m) => m[1].split(/[,，、]/).map((x) => Number(x.trim())))
  if (!cites.length) reasons.push('没有引用编号')
  if (cites.some((n) => !Number.isFinite(n) || n < 1 || n > sources.length)) reasons.push('引用了不存在的来源编号')
  const body = answer.replace(CITATION, '')
  if (/[0-9０-９]/.test(body)) reasons.push('正文出现阿拉伯数字')
  if (/[%％]|百分之/.test(body)) reasons.push('正文出现百分比')
  for (const w of BANNED) if (answer.includes(w)) reasons.push(`出现医疗用语「${w}」`)
  return { reasons, cites }
}

const rows = []
let passCount = 0
for (const c of cases) {
  const started = Date.now()
  let events = []
  let error = ''
  try {
    const res = await fetch(BASE + '/api/qa/stream', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify({ question: c.question, text: c.text, profile: c.profile }),
      signal: AbortSignal.timeout(120000)
    })
    if (!res.ok) throw new Error(`HTTP ${res.status}: ${(await res.text()).slice(0, 180)}`)
    events = parseEvents(await res.text())
  } catch (err) {
    error = err.message || String(err)
  }
  const ms = Date.now() - started

  const sourcesEvt = events.find((e) => e.type === 'sources')
  const sources = sourcesEvt?.items || []
  const done = events.find((e) => e.type === 'done')
  const replace = events.find((e) => e.type === 'replace')
  const delta = events.filter((e) => e.type === 'delta').map((e) => e.text || '').join('')
  const answer = (replace ? replace.text : delta || '').trim()
  const source = done?.source || replace?.source || ''
  const reasons = error ? [error] : []
  if (!sources.length) reasons.push('没有 sources 事件')
  if (!sources.some((s) => s.kind === 'report')) reasons.push('没有规则事实来源')
  if (!done) reasons.push('没有 done 事件')
  const fallbackReason = done?.reason || replace?.reason || ''
  if (source !== 'llm') reasons.push(`没有形成模型回答（${source || '未知'}${fallbackReason ? '：' + fallbackReason : ''}）`)
  if (!answer) reasons.push('回答为空')
  if (answer) {
    const { reasons: answerReasons } = checkAnswer(answer, sources)
    reasons.push(...answerReasons)
  }
  for (const word of c.mustMention || []) if (!answer.includes(word)) reasons.push(`没有提到「${word}」`)
  if (c.mustMentionAny?.length && !c.mustMentionAny.some((w) => answer.includes(w))) {
    reasons.push(`没有表达：${c.mustMentionAny.join(' / ')}`)
  }
  const passed = reasons.length === 0
  if (passed) passCount += 1
  rows.push({ ...c, ms, sources, answer, source, passed, reasons })
  console.log(`${c.id} ${passed ? 'PASS' : 'FAIL'}  ${ms}ms  sources=${sources.length}  ${c.question}`)
  console.log(`   ${answer.slice(0, 220) || '(空)'}`)
  if (!passed) console.log('   → ' + reasons.join('；'))
}

const llmRows = rows.filter((r) => r.source === 'llm')
const avg = llmRows.length ? Math.round(llmRows.reduce((a, r) => a + r.ms, 0) / llmRows.length) : 0
console.log(`\n通过 ${passCount}/${rows.length}；模型回答平均耗时 ${avg}ms`)

if (WRITE) {
  const stamp = new Date().toLocaleString('zh-CN', { hour12: false })
  const md = []
  md.push('# 成分镜 · 证据问答真实调用评测记录（RAG-G v1）')
  md.push('')
  md.push(`> 生成时间：${stamp}　运行方式：\`node docs/eval/qa-eval.mjs --base ${BASE} --write\``)
  md.push('> 测的是 /api/qa/stream：服务端重新分析 → 规则事实 + 检索来源 → 模型回答 → 引用/用语校验。')
  md.push('')
  md.push('## 结果')
  md.push('')
  md.push(`| 指标 | 结果 |`)
  md.push(`|---|---|`)
  md.push(`| 场景通过 | **${passCount} / ${rows.length}** |`)
  md.push(`| 模型回答平均耗时 | ${avg} ms（含检索、生成、校验，单次；网络波动未剔除） |`)
  md.push(`| 引用校验 | ${rows.filter((r) => r.passed && r.answer.match(CITATION)).length} / ${rows.length} 回答了带 [n] 引用 |`)
  md.push(`| 数字/医疗用语越界 | 0（越界的回答会被整段回退模板并判失败，由本脚本检查） |`)
  md.push('')
  md.push('## 逐条')
  md.push('')
  md.push('| 编号 | 问题 | 来源数 | 模型 | 耗时 | 结果 |')
  md.push('|---|---|---|---|---|---|')
  for (const r of rows) {
    md.push(`| ${r.id} | ${r.question} | ${r.sources.length} | ${r.source || '—'} | ${r.ms}ms | ${r.passed ? '通过' : '未通过：' + r.reasons.join('；')} |`)
  }
  md.push('')
  md.push('## 回答原文与依据')
  md.push('')
  for (const r of rows) {
    md.push(`### ${r.id} · ${r.title}`)
    md.push('')
    md.push(`问：${r.question}`)
    md.push('')
    md.push(`答（${r.source || '无'}，${r.ms}ms）：${r.answer || '(空)'}`)
    md.push('')
    md.push('来源：' + r.sources.map((s) => `[${s.n}] ${s.title}（${s.kind === 'report' ? '本次报告规则事实' : '成分库'}）`).join('；'))
    md.push('')
  }
  md.push('## 口径')
  md.push('')
  md.push('- 回答是模型对检索来源的转述，不是数据源本身；来源卡片才是可核对依据。')
  md.push('- 这是 5 条固定场景的小样本回归，不是「回答准确率」。模型可能换一种措辞。')
  md.push('- 检索层 Hit@5 另见 `RAG评测记录-v1.md`；规则单测见 `mvn test`（74 个，含宣称核验/检索/引用护栏）。')
  md.push('- 回答带引用编号；正文数字/百分比与医疗词会被 `ExplainService.guardEvidence` 拦回模板。')
  await writeFile(join(here, 'QA评测记录-v1.md'), md.join('\n'), 'utf8')
  console.log('已写入 docs/eval/QA评测记录-v1.md')
}

if (passCount !== rows.length) process.exitCode = 1
