<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { streamJSON } from '../lib/sse'

/**
 * 有依据的追问（RAG）。
 *
 * 每次提问只发「问题 + 原始成分表 + 档案」；报告事实由服务端重新分析，
 * 不信任浏览器回传的 report。后端先推 sources（编号来源），再推回答。
 */
const props = defineProps({
  text: { type: String, default: '' },
  profile: { type: Object, default: () => ({}) },
  data: { type: Object, default: () => ({}) }
})

const question = ref('')
const asked = ref('')
const answer = ref('')
const sources = ref([])
const trace = ref([])
const notice = ref('')
const sourceKind = ref('')
const busy = ref(false)
const streaming = ref(false)
const settled = ref(false)

let controller = null
let runSeq = 0

const canAsk = computed(() => !!props.text.trim() && !!question.value.trim() && !busy.value)

const suggestions = computed(() => {
  const out = ['这份报告的结论是怎么得出的？']
  const p = props.profile || {}
  if (p.pregnant) out.push('孕期要避开什么，依据是什么？')
  else if (p.sensitive) out.push('敏感肌要留意哪些成分？')
  else out.push('哪些成分需要我留意？')

  const actives = Array.isArray(props.data?.actives) ? props.data.actives : []
  const tail = actives.find((a) => a && a.tier === 'tail')
  if (tail) out.push(`为什么「${tail.name}」算概念添加？`)

  const claims = Array.isArray(props.data?.claims) ? props.data.claims : []
  const concept = claims.find((c) => c && c.status === 'concept')
  if (concept) out.push(`「${concept.label}」的宣称有成分支撑吗？`)
  return out.slice(0, 4)
})

/** 回答里出现过的引用编号：用来高亮对应的来源卡。 */
const citedNums = computed(() => {
  const nums = new Set()
  const re = /\[(\d+(?:\s*[,，、]\s*\d+)*)\]/g
  let m
  while ((m = re.exec(answer.value)) !== null) {
    for (const part of m[1].split(/[,，、]/)) nums.add(Number(part.trim()))
  }
  return nums
})

function stopPending() {
  runSeq += 1
  if (controller) {
    controller.abort()
    controller = null
  }
  streaming.value = false
  busy.value = false
}

function reset() {
  stopPending()
  asked.value = ''
  answer.value = ''
  sources.value = []
  trace.value = []
  notice.value = ''
  sourceKind.value = ''
  settled.value = false
}

watch(
  () => [props.text, props.profile?.skin, props.profile?.sensitive, props.profile?.pregnant, props.data?.researchDone],
  () => {
    if (asked.value) reset()
  }
)

function setStep(evt) {
  if (evt.status === 'done' || evt.status === 'error') {
    for (const item of trace.value) {
      if (item.status === 'running') item.status = 'done'
    }
  }
  const index = trace.value.findIndex((s) => s.id === evt.id)
  const next = { id: evt.id, label: evt.label, status: evt.status }
  if (index >= 0) trace.value.splice(index, 1, next)
  else trace.value.push(next)
}

function handle(evt) {
  if (!evt || typeof evt !== 'object') return
  if (evt.type === 'step') {
    setStep(evt)
    return
  }
  if (evt.type === 'sources') {
    sources.value = Array.isArray(evt.items) ? evt.items : []
    return
  }
  if (evt.type === 'delta') {
    answer.value += evt.text || ''
    return
  }
  if (evt.type === 'replace') {
    answer.value = evt.text || ''
    sourceKind.value = evt.source || ''
    settled.value = true
    if (evt.source === 'template') {
      notice.value = evt.reason ? `本地检索摘要：${evt.reason}` : '本地检索摘要'
    }
    return
  }
  if (evt.type === 'done') {
    settled.value = true
    streaming.value = false
    busy.value = false
    sourceKind.value = evt.source || sourceKind.value
    if (evt.source === 'template' && !notice.value) {
      notice.value = evt.reason ? `本地检索摘要：${evt.reason}` : '本地检索摘要'
    }
  }
}

async function ask(override) {
  const q = String(override ?? question.value).trim()
  if (!q || !props.text.trim() || busy.value) return
  if (override !== undefined) question.value = q

  stopPending()
  const seq = runSeq
  asked.value = q
  answer.value = ''
  sources.value = []
  trace.value = []
  notice.value = ''
  sourceKind.value = ''
  settled.value = false
  streaming.value = true
  busy.value = true

  controller = new AbortController()
  try {
    await streamJSON(
      '/api/qa/stream',
      { question: q, text: props.text, profile: props.profile },
      {
        signal: controller.signal,
        onEvent: (evt) => {
          if (seq === runSeq) handle(evt)
        }
      }
    )
    if (seq === runSeq) {
      streaming.value = false
      busy.value = false
      if (!settled.value && !notice.value) notice.value = '连接中断，这个回答没写完'
    }
  } catch (err) {
    if (seq === runSeq) {
      streaming.value = false
      busy.value = false
      notice.value = err.message || '追问暂时不可用，请稍后再试'
    }
  }
}

function onEnter(event) {
  if (event.isComposing || event.shiftKey) return
  event.preventDefault()
  ask()
}

function useSuggestion(text) {
  question.value = text
  ask(text)
}

onBeforeUnmount(stopPending)
</script>

<template>
  <section v-if="text && text.trim()" id="qa" class="card qa-card reveal" style="--i: 6">
    <div class="sec-head">
      <div class="sec-copy">
        <span class="eyebrow">RAG · 检索增强</span>
        <h2 class="h2 serif">有依据的追问</h2>
      </div>
      <span class="sec-meta">先检索，再回答，逐句标来源</span>
    </div>
    <p class="hint">
      就这一瓶继续问。系统先用 BM25 从成分库召回相关条目，再把「本次报告事实 + 检索到的来源」
      交给模型；回答必须带 [编号]，并经过引用范围、数字和医疗用语校验。
    </p>

    <div v-if="!asked" class="qa-suggest" aria-label="可以这样问">
      <button v-for="s in suggestions" :key="s" type="button" class="qa-sug" @click="useSuggestion(s)">
        {{ s }}
      </button>
    </div>

    <form class="qa-form" @submit.prevent="ask()">
      <label class="sr-only" for="qa-question">就这份报告追问</label>
      <input
        id="qa-question"
        v-model="question"
        class="qa-input"
        type="text"
        maxlength="160"
        autocomplete="off"
        placeholder="例如：孕期能用这瓶吗？烟酰胺为什么算概念添加？"
        @keydown.enter.exact="onEnter"
      />
      <button type="submit" class="qa-btn" :disabled="!canAsk">
        <i v-if="busy" class="spinner" aria-hidden="true"></i>{{ busy ? '检索并回答…' : '追问' }}
      </button>
    </form>

    <div v-if="asked" class="qa-thread" aria-live="polite">
      <p class="qa-asked"><span class="qa-q">问</span>{{ asked }}</p>

      <p v-if="trace.length" class="qa-trace">
        <span v-for="s in trace" :key="s.id" class="qa-step" :class="'is-' + s.status">
          <i class="qa-dot" aria-hidden="true"></i>{{ s.label }}
        </span>
      </p>

      <p v-if="answer" class="qa-answer">{{ answer }}<span v-if="streaming" class="qa-caret" aria-hidden="true"></span></p>
      <p v-else-if="busy" class="qa-wait"><i class="spinner" aria-hidden="true"></i>正在检索成分库中的相关依据…</p>

      <p v-if="notice" class="qa-notice">{{ notice }}</p>
      <p v-else-if="sourceKind === 'llm' && settled" class="qa-verified">
        已通过引用范围、数字与医疗用语校验
      </p>

      <div v-if="sources.length" class="qa-sources">
        <p class="qa-sources-title">本次回答引用的依据（{{ sources.length }} 条）</p>
        <ol class="qa-source-list">
          <li
            v-for="s in sources"
            :key="s.n"
            class="qa-source"
            :class="{ cited: citedNums.has(s.n) }"
          >
            <span class="qa-n">[{{ s.n }}]</span>
            <div class="qa-source-body">
              <div class="qa-source-top">
                <b>{{ s.title }}</b>
                <span class="qa-kind">{{ s.kind === 'report' ? '本次报告 · 规则' : '成分库' }}</span>
                <span v-if="citedNums.has(s.n)" class="qa-used">回答已引用</span>
              </div>
              <p class="qa-source-meta">{{ s.source }}<template v-if="s.ref"> · {{ s.ref }}</template></p>
              <details class="qa-snippet">
                <summary>查看检索到的原文</summary>
                <p>{{ s.snippet || s.content }}</p>
              </details>
            </div>
          </li>
        </ol>
      </div>

      <p v-if="sources.length" class="qa-foot">
        仅依据以上来源回答，不代表医疗建议；AI 研究条目带「待人工复核」的，请把它当线索。
      </p>
    </div>
  </section>
</template>

<style scoped>
.qa-card { position: relative; }

.qa-suggest { display: flex; flex-wrap: wrap; gap: 7px; margin: 2px 0 12px; }

.qa-sug {
  padding: 5px 10px;
  border: 1px dashed var(--line2);
  border-radius: 999px;
  background: transparent;
  color: var(--ink2);
  font-family: var(--sans);
  font-size: 12px;
  line-height: 1.5;
  cursor: pointer;
  transition: border-color .15s ease, background .15s ease;
}

.qa-sug:hover { border-style: solid; background: var(--paper-2); color: var(--ink); }
.qa-sug:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }

.qa-form { display: flex; gap: 8px; align-items: stretch; }

.qa-input {
  flex: 1;
  min-width: 0;
  height: 40px;
  padding: 0 12px;
  border: 1px solid var(--line2);
  border-radius: 8px;
  background: #FFFEFA;
  color: var(--ink);
  font-family: var(--sans);
  font-size: 13px;
  outline: none;
}

.qa-input::placeholder { color: var(--ink3); opacity: .82; }
.qa-input:focus { border-color: var(--accent); box-shadow: var(--focus); }

.qa-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 0 16px;
  border: 1px solid var(--ink);
  border-radius: 8px;
  background: var(--ink);
  color: #FFFDF7;
  font-family: var(--sans);
  font-size: 12.5px;
  cursor: pointer;
}

.qa-btn:hover:not(:disabled) { background: #2F2A24; }
.qa-btn:disabled { opacity: .45; cursor: not-allowed; }
.qa-btn .spinner { width: 11px; height: 11px; border-color: rgba(255, 255, 255, .35); border-top-color: #fff; }

.qa-thread { margin-top: 16px; padding-top: 14px; border-top: 1px solid var(--line); }

.qa-asked { display: flex; gap: 8px; align-items: baseline; margin: 0; font-size: 13px; font-weight: 600; color: var(--ink); }
.qa-q {
  flex-shrink: 0;
  display: inline-grid;
  place-items: center;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--ink);
  color: #FFFDF7;
  font-family: var(--serif);
  font-size: 10px;
  font-weight: 400;
  line-height: 1;
}

.qa-trace { display: flex; flex-wrap: wrap; gap: 10px; margin: 9px 0 0; font-size: 11px; color: var(--ink3); }
.qa-step { display: inline-flex; align-items: center; gap: 5px; line-height: 1.4; }
.qa-dot { width: 5px; height: 5px; border-radius: 50%; background: currentColor; opacity: .38; }
.qa-step.is-running { color: var(--ink2); }
.qa-step.is-running .qa-dot { opacity: 1; animation: qa-pulse 1s ease-in-out infinite; }
.qa-step.is-done .qa-dot { opacity: .9; background: var(--good); }

.qa-answer {
  margin: 11px 0 0;
  color: var(--ink);
  font-size: 14px;
  line-height: 1.95;
  white-space: pre-wrap;
}

.qa-caret {
  display: inline-block;
  width: .5em;
  height: 1em;
  margin-left: 1px;
  vertical-align: -.12em;
  background: currentColor;
  opacity: .5;
  animation: qa-blink 1s steps(1) infinite;
}

.qa-wait { display: flex; align-items: center; gap: 7px; margin: 11px 0 0; color: var(--ink3); font-size: 12px; }
.qa-notice { margin: 9px 0 0; color: var(--warn); font-size: 11.5px; line-height: 1.7; }
.qa-verified { margin: 9px 0 0; color: var(--good); font-size: 11px; }

.qa-sources { margin-top: 13px; }
.qa-sources-title { margin: 0 0 6px; color: var(--ink3); font-size: 10.5px; letter-spacing: .04em; }
.qa-source-list { list-style: none; margin: 0; display: grid; gap: 7px; }

.qa-source {
  display: flex;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: #FFFEFA;
  color: var(--ink3);
}

.qa-source.cited { border-color: var(--accent-line); background: #F8FCFA; }

.qa-n { flex-shrink: 0; font-family: var(--mono); font-size: 10.5px; color: var(--brass); line-height: 1.9; }
.qa-source-body { min-width: 0; flex: 1; }
.qa-source-top { display: flex; flex-wrap: wrap; align-items: baseline; gap: 7px; }
.qa-source-top b { color: var(--ink); font-size: 12px; font-weight: 600; }
.qa-kind { padding: 0 5px; border: 1px solid var(--line); border-radius: 3px; font-size: 9.5px; color: var(--ink3); }
.qa-used { font-size: 9.5px; color: var(--accent); }
.qa-source-meta { margin: 1px 0 0; font-size: 10px; line-height: 1.6; color: var(--ink3); word-break: break-word; }

.qa-snippet { margin-top: 3px; font-size: 11px; color: var(--ink2); }
.qa-snippet summary { cursor: pointer; color: var(--ink3); }
.qa-snippet p { margin: 4px 0 0; line-height: 1.8; white-space: pre-wrap; word-break: break-word; }

.qa-foot { margin: 9px 0 0; color: var(--ink3); font-size: 10.5px; line-height: 1.75; }

@keyframes qa-blink { 50% { opacity: 0; } }
@keyframes qa-pulse { 50% { opacity: .35; } }

@media (max-width: 640px) {
  .qa-form { flex-direction: column; }
  .qa-btn { height: 40px; justify-content: center; }
}

@media (prefers-reduced-motion: reduce) {
  .qa-caret, .qa-step.is-running .qa-dot { animation: none; }
}
</style>
