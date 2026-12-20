<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Check, Loader2, RefreshCw, ScanEye, ShieldCheck, TriangleAlert, X } from 'lucide-vue-next'
import RiskDetailDrawer from '@/components/RiskDetailDrawer.vue'
import { api } from '@/api'
import type { AdminRiskContext, ModerationFinding, MonitorAlert } from '@/types'
import { timeAgo, useMarketStore } from '@/stores/market'
import { verdictMeta } from '@/stores/agent'

const market = useMarketStore()
const { toast, userById } = market

const tab = ref<'alerts' | 'findings'>('alerts')
const loading = ref(false)
const alerts = ref<MonitorAlert[]>([])
const findings = ref<ModerationFinding[]>([])
const alertScope = ref<'open' | 'all'>('open')
const typeScope = ref('all')
const sceneScope = ref('all')
const acting = ref('')

const alertTypes: Record<string, string> = {
  content: '广场内容',
  listing: '商品挂售',
  negotiation: '议价过程',
  dispute: '订单纠纷',
  chat: '私聊对话',
}
const sceneLabels: Record<string, string> = {
  publish: '商品发布',
  post: '广场帖子',
  chat: '聊天消息',
  snapshot: '快照比对',
}
const typeOptions = ['all', 'content', 'listing', 'negotiation', 'dispute', 'chat']
const sceneOptions = ['all', 'publish', 'post', 'chat']

const openAlerts = computed(() => alerts.value.filter((a) => a.status === 'open').length)
const highAlerts = computed(
  () => alerts.value.filter((a) => a.status === 'open' && a.riskLabel === 'high').length,
)
const llmFindings = computed(() => findings.value.filter((f) => f.source === 'llm').length)
const feedbackCount = computed(() => findings.value.filter((f) => f.feedback).length)

const filteredAlerts = computed(() =>
  alerts.value.filter((a) => {
    if (alertScope.value === 'open' && a.status !== 'open') return false
    if (typeScope.value !== 'all' && a.alertType !== typeScope.value) return false
    return true
  }),
)
const filteredFindings = computed(() =>
  findings.value.filter((f) => sceneScope.value === 'all' || f.scene === sceneScope.value),
)

/* 详情抽屉：统一查看告警/审核记录关联的议价任务、商品、帖子、订单、会话 */
const detailOpen = ref(false)
const detailLoading = ref(false)
const detailAlert = ref<MonitorAlert | null>(null)
const detailFinding = ref<ModerationFinding | null>(null)
const detailContext = ref<AdminRiskContext | null>(null)

function openDetail(next: { alert?: MonitorAlert; finding?: ModerationFinding; context?: AdminRiskContext }) {
  detailAlert.value = next.alert ?? null
  detailFinding.value = next.finding ?? null
  detailContext.value = next.context ?? null
  detailOpen.value = true
}

function closeDetail() {
  detailOpen.value = false
}

async function openAlertDetail(item: MonitorAlert) {
  openDetail({ alert: item, context: {} })
  detailLoading.value = true
  try {
    const res = await api.adminAlertDetail(item.id)
    detailAlert.value = res.alert
    detailContext.value = res.context
  } catch (error) {
    toast(error instanceof Error ? error.message : '加载风险详情失败', 'warn')
  } finally {
    detailLoading.value = false
  }
}

async function openFindingDetail(item: ModerationFinding) {
  openDetail({ finding: item, context: {} })
  detailLoading.value = true
  try {
    const res = await api.adminFindingDetail(item.id)
    detailFinding.value = res.finding
    detailContext.value = res.context
  } catch (error) {
    toast(error instanceof Error ? error.message : '加载审核详情失败', 'warn')
  } finally {
    detailLoading.value = false
  }
}

async function load() {
  loading.value = true
  try {
    const [alertRes, findingRes] = await Promise.all([
      api.monitorAlerts('all', 'all', 100),
      api.moderationQueue('all', 100),
    ])
    alerts.value = alertRes.items
    findings.value = findingRes.items
  } catch (error) {
    toast(error instanceof Error ? error.message : '加载风控队列失败', 'warn')
  } finally {
    loading.value = false
  }
}

async function feedbackAlert(item: MonitorAlert, disposition: 'confirmed' | 'false_positive') {
  acting.value = item.id
  try {
    const updated = await api.monitorFeedback(item.id, disposition)
    item.status = updated.status
    item.disposition = updated.disposition
    item.handledAt = updated.handledAt
    toast(disposition === 'confirmed' ? '已确认风险，写入人工复核记录' : '已判定误报，将用于校准监控 Agent')
  } catch (error) {
    toast(error instanceof Error ? error.message : '提交反馈失败', 'warn')
  } finally {
    acting.value = ''
  }
}

async function feedbackFinding(item: ModerationFinding, feedback: 'confirmed' | 'false_positive') {
  acting.value = item.id
  try {
    const updated = await api.moderationFeedback(item.id, feedback)
    item.feedback = updated.feedback
    toast(
      feedback === 'confirmed'
        ? '已确认违规，将作为后续语义审核的校准样例'
        : '已标记误报，后续同场景审核会参考该结论',
    )
  } catch (error) {
    toast(error instanceof Error ? error.message : '提交反馈失败', 'warn')
  } finally {
    acting.value = ''
  }
}

onMounted(load)
</script>

<template>
  <div class="space-y-4">
    <div class="flex flex-wrap items-center gap-3 rounded-2xl border border-ink/10 bg-[#F7FBFF] p-3">
      <div class="flex gap-1.5">
        <button class="chip !px-3 !py-1.5 !text-[12px]" :class="{ 'chip-on': tab === 'alerts' }" @click="tab = 'alerts'">
          <TriangleAlert :size="12" /> 风险观察
          <span class="ml-1 font-mono text-[9px]">{{ openAlerts }}</span>
        </button>
        <button class="chip !px-3 !py-1.5 !text-[12px]" :class="{ 'chip-on': tab === 'findings' }" @click="tab = 'findings'">
          <ScanEye :size="12" /> 审核记录
          <span class="ml-1 font-mono text-[9px]">{{ findings.length }}</span>
        </button>
      </div>

      <div v-if="tab === 'alerts'" class="ml-auto flex flex-wrap gap-1.5">
        <button class="chip !px-2.5 !py-1 !text-[11px]" :class="{ 'chip-on': alertScope === 'open' }" @click="alertScope = 'open'">
          待复核 {{ openAlerts }}
        </button>
        <button class="chip !px-2.5 !py-1 !text-[11px]" :class="{ 'chip-on': alertScope === 'all' }" @click="alertScope = 'all'">
          全部
        </button>
        <select
          v-model="typeScope"
          class="rounded-lg border border-ink/15 bg-white px-2 py-1 text-[11px] text-ink2 outline-none"
        >
          <option v-for="t in typeOptions" :key="t" :value="t">{{ t === 'all' ? '全部类型' : alertTypes[t] }}</option>
        </select>
      </div>
      <div v-else class="ml-auto flex flex-wrap gap-1.5">
        <button
          v-for="s in sceneOptions"
          :key="s"
          class="chip !px-2.5 !py-1 !text-[11px]"
          :class="{ 'chip-on': sceneScope === s }"
          @click="sceneScope = s"
        >
          {{ s === 'all' ? '全部场景' : sceneLabels[s] }}
        </button>
      </div>

      <button class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]" :disabled="loading" @click="load">
        <Loader2 v-if="loading" :size="11" class="animate-spin" />
        <RefreshCw v-else :size="11" /> 刷新
      </button>
    </div>

    <!-- 概览 -->
    <div class="grid gap-3 sm:grid-cols-4">
      <div class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-3">
        <p class="font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">待复核风险</p>
        <p class="mt-1 font-serif text-[20px] font-semibold">{{ openAlerts }}</p>
      </div>
      <div class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-3">
        <p class="font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">高风险观察</p>
        <p class="mt-1 font-serif text-[20px] font-semibold">{{ highAlerts }}</p>
      </div>
      <div class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-3">
        <p class="font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">语义审核结论</p>
        <p class="mt-1 font-serif text-[20px] font-semibold">{{ llmFindings }}</p>
      </div>
      <div class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-3">
        <p class="font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">人工反馈样例</p>
        <p class="mt-1 font-serif text-[20px] font-semibold">{{ feedbackCount }}</p>
      </div>
    </div>

    <!-- 风险观察 -->
    <div v-if="tab === 'alerts'" class="grid gap-3 md:grid-cols-2">
      <article v-for="a in filteredAlerts" :key="a.id" class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-4">
        <div class="flex flex-wrap items-center gap-2">
          <span
            class="inline-block whitespace-nowrap rounded-full px-2 py-0.5 font-mono text-[9px]"
            :class="a.riskLabel === 'high' ? 'bg-azure/15 text-azure' : 'bg-cyan/15 text-ink2'"
          >
            {{ a.riskLabel === 'high' ? '高风险' : '关注' }}
          </span>
          <span class="inline-block whitespace-nowrap rounded-full bg-ink/[0.06] px-2 py-0.5 font-mono text-[9px] text-ink2">
            {{ alertTypes[a.alertType] ?? a.alertType }}
          </span>
          <span
            class="inline-block whitespace-nowrap rounded-full px-2 py-0.5 font-mono text-[9px]"
            :class="
              a.status === 'open'
                ? 'bg-azure/10 text-azure'
                : a.status === 'confirmed'
                  ? 'bg-teal/10 text-teal'
                  : 'bg-ink/[0.06] text-ink3'
            "
          >
            {{ a.status === 'open' ? '待复核' : a.status === 'confirmed' ? '已确认风险' : '判定误报' }}
          </span>
          <span class="ml-auto font-mono text-[9px] text-ink3">{{ timeAgo(a.createdAt) }}</span>
        </div>

        <h3 class="mt-2.5 font-serif text-[13.5px] font-semibold">{{ a.title }}</h3>
        <p class="mt-1 text-[11.5px] leading-relaxed text-ink2">{{ a.summary }}</p>

        <ul v-if="a.evidence?.length" class="mt-2 space-y-1">
          <li
            v-for="(e, idx) in a.evidence"
            :key="idx"
            class="rounded-md bg-ink/[0.04] px-2 py-1 font-mono text-[10px] leading-relaxed text-ink2"
          >
            证据：{{ e }}
          </li>
        </ul>

        <p v-if="a.suggestion" class="mt-1.5 rounded-md bg-azure/[0.05] px-2 py-1 text-[10.5px] leading-relaxed text-azure">
          建议：{{ a.suggestion }}
        </p>

        <div class="mt-2.5 flex flex-wrap items-center gap-2 border-t border-dashed border-ink/15 pt-2.5">
          <span class="font-mono text-[9px] text-ink3">
            置信度 {{ Math.round((a.confidence ?? 0) * 100) }}% · 对象 {{ a.targetType }} / {{ a.targetId }}
          </span>
          <span v-if="a.userId" class="text-[10px] text-ink3">{{ userById(a.userId)?.name ?? a.userId }}</span>
          <button class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]" @click="openAlertDetail(a)">
            <ScanEye :size="10" /> 查看详情
          </button>
          <div v-if="a.status === 'open'" class="ml-auto flex gap-1.5">
            <button
              class="btn btn-teal btn-sm !px-2 !py-1 !text-[10px]"
              :disabled="acting === a.id"
              @click="feedbackAlert(a, 'confirmed')"
            >
              <Check :size="10" /> 确认风险
            </button>
            <button
              class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]"
              :disabled="acting === a.id"
              @click="feedbackAlert(a, 'false_positive')"
            >
              <X :size="10" /> 判定误报
            </button>
          </div>
          <span v-else class="ml-auto flex items-center gap-1 font-mono text-[9.5px] text-ink3">
            <ShieldCheck :size="10" /> 已回流人工结论
          </span>
        </div>
      </article>
      <div
        v-if="!filteredAlerts.length"
        class="md:col-span-2 rounded-2xl border border-dashed border-ink/20 py-12 text-center text-[12px] text-ink3"
      >
        {{ loading ? '正在加载风险观察…' : '当前筛选下没有风险观察记录' }}
      </div>
    </div>

    <!-- 审核记录 -->
    <div v-else class="grid gap-3 md:grid-cols-2">
      <article v-for="f in filteredFindings" :key="f.id" class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-4">
        <div class="flex flex-wrap items-center gap-2">
          <span class="rounded border px-1.5 py-0.5 font-mono text-[9px] font-semibold" :class="verdictMeta[f.verdict].cls">
            {{ verdictMeta[f.verdict].label }}
          </span>
          <span class="font-mono text-[9px] text-ink3">{{ f.rule }}</span>
          <span class="inline-block whitespace-nowrap rounded-full bg-ink/[0.06] px-2 py-0.5 font-mono text-[9px] text-ink2">
            {{ sceneLabels[f.scene] ?? f.scene }}
          </span>
          <span class="ml-auto font-mono text-[9px] text-ink3">
            {{ f.source === 'llm' ? 'LLM 语义判断' : '规则引擎' }}
            <template v-if="f.confidence != null"> · {{ Math.round(f.confidence * 100) }}%</template>
            <template v-if="f.createdAt"> · {{ timeAgo(f.createdAt) }}</template>
          </span>
        </div>

        <h3 class="mt-2.5 font-serif text-[13.5px] font-semibold">{{ f.target }}</h3>
        <p class="mt-1 text-[11.5px] leading-relaxed text-ink2">{{ f.message }}</p>
        <p v-if="f.evidence" class="mt-1.5 rounded-md bg-ink/[0.04] px-2 py-1 font-mono text-[10px] leading-relaxed text-ink2">
          证据：「{{ f.evidence }}」
        </p>
        <p v-if="f.fix" class="mt-1.5 rounded-md bg-azure/[0.05] px-2 py-1 text-[10.5px] leading-relaxed text-azure">
          建议：{{ f.fix }}
        </p>

        <div class="mt-2.5 flex flex-wrap items-center gap-2 border-t border-dashed border-ink/15 pt-2.5">
          <span v-if="f.feedback" class="font-mono text-[9.5px] text-ink3">
            {{ f.feedback === 'false_positive' ? '人工判定：误报' : '人工确认：违规' }}
          </span>
          <span v-else class="font-mono text-[9.5px] text-ink3">尚未人工复核</span>
          <button class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]" @click="openFindingDetail(f)">
            <ScanEye :size="10" /> 查看详情
          </button>
          <div v-if="f.verdict !== 'pass' && !f.feedback" class="ml-auto flex gap-1.5">
            <button
              class="btn btn-teal btn-sm !px-2 !py-1 !text-[10px]"
              :disabled="acting === f.id"
              @click="feedbackFinding(f, 'confirmed')"
            >
              <Check :size="10" /> 确认违规
            </button>
            <button
              class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]"
              :disabled="acting === f.id"
              @click="feedbackFinding(f, 'false_positive')"
            >
              <X :size="10" /> 标记误报
            </button>
          </div>
        </div>
      </article>
      <div
        v-if="!filteredFindings.length"
        class="md:col-span-2 rounded-2xl border border-dashed border-ink/20 py-12 text-center text-[12px] text-ink3"
      >
        {{ loading ? '正在加载审核记录…' : '当前场景下没有审核记录' }}
      </div>
    </div>

    <RiskDetailDrawer
      :open="detailOpen"
      :loading="detailLoading"
      :alert="detailAlert"
      :finding="detailFinding"
      :context="detailContext"
      @close="closeDetail"
    />
  </div>
</template>
