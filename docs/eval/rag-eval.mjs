#!/usr/bin/env node
/**
 * 成分镜 · 检索层评测（RAG 的 R）
 *
 * 只测「该找的知识有没有排进前五」，不调用模型，可重复运行。
 * 名称类问题要求点名成分全部进 Top-5；类别类问题（anyOf）只要命中一个相关成分即通过。
 * 另外给出 MRR@5：第一个相关结果排得越靠前越高。
 *
 * 用法：
 *   node docs/eval/rag-eval.mjs --base http://127.0.0.1:8082
 *   node docs/eval/rag-eval.mjs --base http://127.0.0.1:8082 --write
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
const K = 5

const spec = JSON.parse(await readFile(join(here, 'rag-cases.json'), 'utf8'))

async function search(query) {
  const res = await fetch(`${BASE}/api/qa/search?q=${encodeURIComponent(query)}&k=${K}`, {
    signal: AbortSignal.timeout(15000)
  })
  if (!res.ok) throw new Error(`search HTTP ${res.status}: ${(await res.text()).slice(0, 160)}`)
  return res.json()
}

const rows = []
let hit = 0
let rrSum = 0
for (const c of spec) {
  const data = await search(c.query)
  const titles = (data.items || []).map((it) => it.title)
  let pass
  let firstRank = 0
  if (Array.isArray(c.expect) && c.expect.length) {
    pass = c.expect.every((name) => titles.includes(name))
    const indices = c.expect.map((name) => titles.indexOf(name)).filter((i) => i >= 0)
    if (indices.length) firstRank = Math.min(...indices) + 1
  } else {
    const hits = titles.map((t, i) => (c.anyOf || []).includes(t) ? i + 1 : null).filter(Boolean)
    pass = hits.length > 0
    firstRank = hits.length ? Math.min(...hits) : 0
  }
  if (pass) hit += 1
  if (firstRank) rrSum += 1 / firstRank
  rows.push({ ...c, got: titles, pass, firstRank })
  console.log(
    `${c.id} ${pass ? 'PASS' : 'FAIL'}  rr=${firstRank ? (1 / firstRank).toFixed(2) : '0.00'}  ` +
      `${c.query}  →  ${titles.slice(0, 4).join(' | ')}`
  )
}

const total = spec.length
const mrr = total ? rrSum / total : 0
console.log(`\nHit@${K}: ${hit}/${total} = ${((hit / total) * 100).toFixed(1)}%　MRR@${K}: ${mrr.toFixed(3)}`)

if (WRITE) {
  const stamp = new Date().toLocaleString('zh-CN', { hour12: false })
  const md = []
  md.push('# 成分镜 · 检索层评测记录（RAG-R v1）')
  md.push('')
  md.push(`> 生成时间：${stamp}　运行方式：\`node docs/eval/rag-eval.mjs --base ${BASE} --write\``)
  md.push('> 本评测不调用模型，只测 EvidenceRetriever：问题 → 成分库知识片段 Top-5。')
  md.push('')
  md.push('## 口径')
  md.push('')
  md.push(`- 共 ${total} 条查询：点名的成分必须全部进入 Top-${K}；类别问题（anyOf）命中任一相关成分即通过。`)
  md.push('- MRR@5 = 第一个相关结果排名倒数的平均值。')
  md.push('- 「实体识别」不在这里评测：这瓶里是什么成分仍由精确/别名匹配决定，检索只负责为回答找资料。')
  md.push('- 检索是词法的：BM25（中文相邻二元词）+ 完整成分名/别名加权，无外部 embedding、无 API 费用。')
  md.push('')
  md.push('## 结果')
  md.push('')
  md.push(`| 指标 | 结果 |`)
  md.push(`|---|---|`)
  md.push(`| Hit@${K} | **${hit} / ${total}（${((hit / total) * 100).toFixed(1)}%）** |`)
  md.push(`| MRR@${K} | **${mrr.toFixed(3)}** |`)
  md.push('')
  md.push('## 逐条')
  md.push('')
  md.push(`| 编号 | 查询 | 期望 | Top-${K}（截前 4） | 排名 | 结果 |`)
  md.push('|---|---|---|---|---|---|')
  for (const r of rows) {
    const expect = r.expect && r.expect.length ? r.expect.join('、') : '任一：' + (r.anyOf || []).join('、')
    md.push(`| ${r.id} | ${r.query} | ${expect} | ${r.got.slice(0, 4).join(' / ').replace(/\|/g, '\\|')} | ${r.firstRank || '—'} | ${r.pass ? '通过' : '未通过'} |`)
  }
  md.push('')
  md.push('## 复现')
  md.push('')
  md.push('```powershell')
  md.push('cd E:\\AIWEB\\server')
  md.push('mvn -B -q -DskipTests package')
  md.push('java -jar target\\cosme-backend-1.0.0.jar --server.port=8082')
  md.push('cd E:\\AIWEB')
  md.push('node docs/eval/rag-eval.mjs --base http://127.0.0.1:8082 --write')
  md.push('```')
  md.push('')
  md.push('> 注意：这是检索层的小规模回归集，不是「RAG 正确率」；生成层的事实一致性/引用校验另见 `评测记录-v2-国赛.md`。')
  await writeFile(join(here, 'RAG评测记录-v1.md'), md.join('\n'), 'utf8')
  console.log('已写入 docs/eval/RAG评测记录-v1.md')
}

if (hit !== total) process.exitCode = 1
