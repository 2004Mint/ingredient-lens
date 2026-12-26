#!/usr/bin/env node
/**
 * 国赛版浏览器冒烟（可选，需要本机 Edge / Chromium，不下载浏览器）。
 *
 * 前置：
 *   - 后端在 127.0.0.1:8082（已配置文本模型，或者接受问答回退本地摘要）
 *   - 前端 npm run dev 在 127.0.0.1:5173
 * 运行：cd web && npm run e2e:smoke
 * 环境变量：BASE_URL、BROWSER_PATH（默认自动找 Windows Edge / Chrome）。
 */
import { chromium } from 'playwright-core'
import { existsSync } from 'node:fs'
import { mkdir } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const here = dirname(fileURLToPath(import.meta.url))
const repoRoot = join(here, '..', '..')
const BASE_URL = process.env.BASE_URL || 'http://127.0.0.1:5173'
const shotDir = join(repoRoot, 'docs', 'screenshots')

const candidates = [
  process.env.BROWSER_PATH,
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
  '/usr/bin/google-chrome',
  '/usr/bin/chromium'
].filter(Boolean)
const executablePath = candidates.find((p) => existsSync(p))
if (!executablePath) {
  console.error('未找到 Edge/Chrome；设置 BROWSER_PATH 后重试')
  process.exit(2)
}

const browser = await chromium.launch({ headless: true, executablePath })
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, locale: 'zh-CN' })
const page = await context.newPage()
const errors = []
page.on('console', (m) => {
  if (m.type() === 'error') errors.push('console: ' + m.text())
})
page.on('pageerror', (e) => errors.push('pageerror: ' + e.message))

try {
  await page.goto(BASE_URL + '/?sample=1&research=0', { waitUntil: 'domcontentloaded' })
  await page.waitForSelector('#claims', { timeout: 30000 })
  await page.waitForSelector('#qa', { timeout: 30000 })

  const headline = (await page.locator('#verdict .vhead').innerText()).trim()
  const chips = await page.locator('#claims .cv-chip').count()
  const firstClaim = (await page.locator('#claims .cv-claim').innerText()).trim()
  const firstStatus = (await page.locator('#claims .cv-status').innerText()).trim()
  const firstSummary = (await page.locator('#claims .cv-summary').innerText()).trim()
  if (chips !== 8) throw new Error(`宣称核验应有 8 条，实际 ${chips}`)
  if (firstClaim !== '美白提亮' || !firstStatus.includes('概念添加')) {
    throw new Error(`默认宣称核验不符合预期：${firstClaim} / ${firstStatus}`)
  }
  if (!firstSummary.includes('烟酰胺') || !firstSummary.includes('第 12 位')) {
    throw new Error('宣称核验摘要没有指出烟酰胺在第 12 位：' + firstSummary)
  }

  await mkdir(shotDir, { recursive: true })
  await page.screenshot({ path: join(shotDir, 'national-report-claim.png'), fullPage: false })

  await page.locator('#claims .cv-chip').filter({ hasText: '保湿滋润' }).click()
  const secondStatus = (await page.locator('#claims .cv-status').innerText()).trim()
  if (!secondStatus.includes('有支撑')) throw new Error('切换「保湿滋润」应显示位次有支撑，实际：' + secondStatus)

  await page.locator('#qa').scrollIntoViewIfNeeded()
  if ((await page.locator('#qa .qa-sug').count()) < 2) throw new Error('追问建议少于 2 条')
  await page.locator('#qa .qa-sug').first().click()
  await page.waitForSelector('#qa .qa-answer', { timeout: 60000 })
  await page.waitForSelector('#qa .qa-verified, #qa .qa-notice', { timeout: 60000 })
  await page.waitForTimeout(500)

  const answer = (await page.locator('#qa .qa-answer').innerText()).trim()
  const sources = await page.locator('#qa .qa-source').count()
  const cited = await page.locator('#qa .qa-source.cited').count()
  const trace = (await page.locator('#qa .qa-trace').innerText()).replace(/\s+/g, ' ').trim()
  if (answer.length < 15) throw new Error('追问回答为空或过短')
  if (sources < 1) throw new Error('没有展示编号来源')
  if (cited < 1) throw new Error('没有任何来源被标为「回答已引用」')
  if (!/引用编号与用语校验通过/.test(trace)) throw new Error('步骤条里没有引用校验通过：' + trace)
  if (!/\[\d+\]/.test(answer)) throw new Error('回答正文没有 [n] 引用编号')
  if (errors.length) throw new Error('浏览器 console/page error：' + errors.join(' | '))

  await page.locator('#qa').screenshot({ path: join(shotDir, 'national-report-qa.png') })

  console.log('PASS  browser smoke')
  console.log('  headline:', headline)
  console.log(`  claims: ${chips} chips; ${firstClaim} -> ${firstStatus}; 保湿滋润 -> ${secondStatus}`)
  console.log(`  QA: ${answer.length} chars; sources=${sources}; cited=${cited}`)
  console.log('  trace:', trace)
  console.log('  console errors: 0')
} finally {
  await browser.close()
}
