<script setup>
import { computed, ref, watch } from 'vue'

/**
 * 宣称核验：把「广告说的」和「成分表里写的」并排放。
 * 三档结论都由后端 ClaimService 的确定性规则算出，本组件只负责展示与切换。
 */
const props = defineProps({
  claims: { type: Array, default: () => [] }
})
defineEmits(['select'])

const selectedId = ref('')

/** 默认先展示最有信息量的一条：疑似概念添加 → 位次有支撑 → 其他。 */
function pickDefault(list) {
  if (!Array.isArray(list) || !list.length) return ''
  const concept = list.find((c) => c && c.status === 'concept')
  const supported = list.find((c) => c && c.status === 'supported')
  return (concept || supported || list[0]).id || ''
}

watch(
  () => props.claims,
  (list) => {
    if (!Array.isArray(list) || !list.length) {
      selectedId.value = ''
      return
    }
    if (!list.some((c) => c && c.id === selectedId.value)) selectedId.value = pickDefault(list)
  },
  { immediate: true }
)

const selected = computed(
  () => (props.claims || []).find((c) => c && c.id === selectedId.value) || null
)

const conceptCount = computed(
  () => (props.claims || []).filter((c) => c && c.status === 'concept').length
)

function tone(status) {
  if (status === 'supported') return 'ok'
  if (status === 'concept') return 'warn'
  if (status === 'unverified') return 'wait'
  return 'none'
}

function shortStatus(status) {
  if (status === 'supported') return '有支撑'
  if (status === 'concept') return '概念添加'
  if (status === 'unverified') return '待补全'
  return '无对应'
}
</script>

<template>
  <section v-if="claims && claims.length" id="claims" class="card claim-card reveal" style="--i: 5">
    <div class="sec-head">
      <div class="sec-copy">
        <span class="eyebrow">宣称 × 成分表</span>
        <h2 class="h2 serif">宣称核验</h2>
      </div>
      <span v-if="conceptCount" class="sec-meta">{{ conceptCount }} 条疑似概念添加</span>
    </div>
    <p class="hint">
      选一条常见宣称，看看配方里有没有对应的责任成分、排在第几位。这里核验的是<strong>位次证据</strong>，
      不是功效验证，也不测浓度。
    </p>

    <div class="cv-chips" role="tablist" aria-label="选择要核验的宣称">
      <button
        v-for="c in claims"
        :key="c.id"
        type="button"
        role="tab"
        class="cv-chip"
        :class="['cv-' + tone(c.status), { on: selected && selected.id === c.id }]"
        :aria-selected="!!(selected && selected.id === c.id)"
        @click="selectedId = c.id"
      >
        <i aria-hidden="true"></i>{{ c.label }}
        <span class="cv-chip-state">{{ shortStatus(c.status) }}</span>
      </button>
    </div>

    <div v-if="selected" class="cv-panel" :class="'cv-' + tone(selected.status)" role="tabpanel">
      <div class="cv-top">
        <div>
          <p class="cv-question">{{ selected.question }}</p>
          <h3 class="cv-claim">{{ selected.label }}</h3>
        </div>
        <span class="cv-status">{{ selected.statusText }}</span>
      </div>

      <p class="cv-summary">{{ selected.summary }}</p>

      <ul v-if="selected.matched && selected.matched.length" class="cv-list">
        <li v-for="m in selected.matched" :key="m.name + '-' + m.position">
          <button type="button" class="cv-name ing-link" title="查看成分详情" @click="$emit('select', m.name)">
            {{ m.name }}
          </button>
          <span class="cv-pos tnum">第 {{ m.position }} 位</span>
          <span class="cv-cat">{{ m.cat }}</span>
          <span v-if="m.conceptAdded" class="cv-tail">配方后段</span>
          <span class="cv-why">{{ m.why }}</span>
        </li>
      </ul>
      <p v-else class="cv-empty">
        {{ selected.status === 'unverified'
          ? `有 ${selected.unknownCount || 0} 个成分还没收录，先不能下「没有对应成分」的结论。`
          : '已识别的成分里没有找到承担这条宣称的已知功效成分。' }}
      </p>

      <div class="cv-foot">
        <details class="cv-rule">
          <summary>这条怎么判</summary>
          <p>{{ selected.rule }} 判定编号：{{ selected.ruleId }}。</p>
        </details>
        <span class="cv-rule-id">规则 {{ selected.ruleId }}</span>
      </div>
    </div>

    <p class="cv-disclaimer">
      只核验「有没有对应成分、排在第几」；不验证实际功效，也不代表浓度达到起效量。产品不评价商品优劣。
    </p>
  </section>
</template>

<style scoped>
.claim-card { padding-bottom: 18px; }

.cv-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin: 2px 0 16px;
}

.cv-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px 5px 9px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: #FFFDF8;
  color: var(--ink2);
  font-family: var(--sans);
  font-size: 12px;
  line-height: 1.5;
  cursor: pointer;
  transition: border-color .15s ease, background .15s ease;
}

.cv-chip i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--ink3);
  flex-shrink: 0;
}

.cv-chip-state { font-size: 10px; color: var(--ink3); }

.cv-chip.cv-ok i { background: var(--good); }
.cv-chip.cv-warn i { background: var(--warn); }
.cv-chip.cv-wait i { background: var(--brass); }
.cv-chip.cv-none i { background: var(--line2); }

.cv-chip:hover { border-color: var(--line2); background: #fff; }
.cv-chip.on {
  border-color: var(--ink);
  background: var(--paper-2);
  color: var(--ink);
  font-weight: 600;
}

.cv-chip:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }

.cv-panel {
  position: relative;
  padding: 16px 17px 12px;
  border: 1px solid var(--line);
  border-left: 3px solid var(--line2);
  border-radius: 10px;
  background: linear-gradient(180deg, #FFFEFA, #FBF8F0);
}

.cv-panel.cv-ok { border-left-color: var(--good); }
.cv-panel.cv-warn { border-left-color: var(--warn); }
.cv-panel.cv-wait { border-left-color: var(--brass); }

.cv-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.cv-question { color: var(--ink3); font-size: 12px; line-height: 1.7; }

.cv-claim {
  margin: 2px 0 0;
  color: var(--ink);
  font-family: var(--serif);
  font-size: 22px;
  font-weight: 600;
  line-height: 1.35;
}

.cv-status {
  flex-shrink: 0;
  padding: 4px 10px;
  border: 1px solid currentColor;
  border-radius: 5px;
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: .05em;
  line-height: 1.6;
}

.cv-ok .cv-status { color: var(--good); background: var(--good-soft); border-color: var(--good-line); }
.cv-warn .cv-status { color: var(--warn); background: var(--warn-soft); border-color: var(--warn-line); }
.cv-wait .cv-status { color: var(--brass); background: var(--brass-soft); border-color: var(--brass-line); }
.cv-none .cv-status { color: var(--ink2); background: var(--paper-2); border-color: var(--line); }

.cv-summary {
  margin: 9px 0 0;
  color: var(--ink2);
  font-size: 13px;
  line-height: 1.9;
}

.cv-list {
  list-style: none;
  margin: 12px 0 0;
  border-top: 1px solid var(--line);
}

.cv-list li {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 5px 9px;
  padding: 8px 0;
  border-bottom: 1px dashed var(--line);
  font-size: 12px;
}

.cv-name {
  border: 0;
  background: none;
  padding: 0;
  color: var(--ink);
  font-family: var(--sans);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  text-decoration: underline;
  text-decoration-color: var(--line2);
  text-underline-offset: 3px;
}

.cv-name:hover { color: var(--accent); }
.cv-pos { font-family: var(--mono); font-size: 11px; color: var(--ink); }
.cv-cat { color: var(--ink3); font-size: 11px; }
.cv-tail {
  padding: 0 5px;
  border-radius: 3px;
  background: var(--warn-soft);
  color: var(--warn);
  font-size: 10px;
}
.cv-why { margin-left: auto; color: var(--ink3); font-size: 10.5px; }

.cv-empty { margin: 12px 0 0; color: var(--ink3); font-size: 12px; line-height: 1.8; }

.cv-foot {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-top: 10px;
  font-size: 11px;
  color: var(--ink3);
}

.cv-rule summary { cursor: pointer; color: var(--ink2); }
.cv-rule p { margin: 5px 0 0; line-height: 1.8; max-width: 48em; }
.cv-rule-id { flex-shrink: 0; font-family: var(--mono); font-size: 9.5px; letter-spacing: .04em; opacity: .7; }

.cv-disclaimer {
  margin: 12px 0 0;
  color: var(--ink3);
  font-size: 10.5px;
  line-height: 1.75;
}

@media (max-width: 640px) {
  .cv-why { margin-left: 0; flex-basis: 100%; }
  .cv-rule-id { display: none; }
}
</style>
