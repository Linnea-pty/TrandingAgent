<script setup lang="ts">
import { computed } from 'vue'
import {
  Bot,
  CircleDot,
  Gavel,
  MessageCircle,
  Package,
  ScanEye,
  ShieldCheck,
  TriangleAlert,
  X,
} from 'lucide-vue-next'
import type { AdminRiskContext, ModerationFinding, MonitorAlert } from '@/types'
import { timeAgo, useMarketStore } from '@/stores/market'
import { verdictMeta } from '@/stores/agent'

const props = withDefaults(
  defineProps<{
    open: boolean
    loading?: boolean
    title?: string
    alert?: MonitorAlert | null
    finding?: ModerationFinding | null
    context?: AdminRiskContext | null
  }>(),
  { loading: false, title: '详情', alert: null, finding: null, context: null },
)
defineEmits<{ (e: 'close'): void }>()

const market = useMarketStore()
const { productById, userById } = market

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
const taskStatusText: Record<string, string> = {
  clarifying: '待澄清',
  searching: '检索中',
  negotiating: '议价中',
  awaiting: '待确认',
  done: '已完成',
  failed: '已降级',
}
const laneStatusText: Record<string, string> = {
  queued: '排队中',
  running: '议价中',
  won: '已成交',
  backup: '备选',
  lost: '已放弃',
  blocked: '已拦截',
}
const alertStatusText: Record<string, string> = {
  open: '待复核',
  confirmed: '已确认风险',
  dismissed: '判定误报',
}

const headerTitle = computed(() => {
  if (props.title && props.title !== '详情') return props.title
  if (props.alert) return '风险观察详情'
  if (props.finding) return '审核记录详情'
  return props.title
})

const hasContext = computed(
  () =>
    Boolean(props.context?.task) ||
    Boolean(props.context?.product) ||
    Boolean(props.context?.post) ||
    Boolean(props.context?.order) ||
    Boolean(props.context?.conversation),
)

function formatTime(value?: string) {
  if (!value) return '-'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN')
}
</script>

<template>
  <Teleport to="body">
    <Transition
      enter-active-class="transition duration-200 ease-out"
      enter-from-class="opacity-0"
      leave-active-class="transition duration-150 ease-in"
      leave-to-class="opacity-0"
    >
      <div v-if="open" class="fixed inset-0 z-[80]">
        <div class="absolute inset-0 bg-ink/30 backdrop-blur-[2px]" @click="$emit('close')" />
        <aside
          class="absolute right-0 top-0 flex h-full w-full max-w-[780px] flex-col border-l border-azure/20 bg-[#F4F9FF] shadow-2xl"
        >
          <header
            class="flex items-start gap-3 border-b border-azure/10 bg-gradient-to-r from-azure/[0.08] to-neon/[0.08] px-5 py-4"
          >
            <span class="mt-0.5 grid h-8 w-8 place-items-center rounded-lg border border-azure/25 bg-white/70 text-azure">
              <ScanEye :size="16" />
            </span>
            <div class="min-w-0 flex-1">
              <h2 class="font-display text-[15px] font-semibold">{{ headerTitle }}</h2>
              <p class="mt-0.5 font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">
                审核证据 · 对象上下文 · 可追溯过程
              </p>
            </div>
            <button
              class="rounded-md p-1 text-ink3 transition hover:bg-white hover:text-ink"
              aria-label="关闭详情"
              @click="$emit('close')"
            >
              <X :size="16" />
            </button>
          </header>

          <div class="flex-1 space-y-5 overflow-y-auto px-5 py-4">
            <div
              v-if="loading"
              class="rounded-2xl border border-dashed border-azure/25 bg-white/60 px-4 py-12 text-center text-[12px] text-ink3"
            >
              正在加载详情…
            </div>

            <template v-else>
              <!-- 风险观察基本信息 -->
              <section v-if="alert" class="rounded-2xl border border-ink/10 bg-white/75 p-4">
                <div class="flex flex-wrap items-center gap-2">
                  <span
                    class="inline-block whitespace-nowrap rounded-full px-2 py-0.5 font-mono text-[9px]"
                    :class="alert.riskLabel === 'high' ? 'bg-azure/15 text-azure' : 'bg-cyan/15 text-ink2'"
                  >
                    {{ alert.riskLabel === 'high' ? '高风险' : '关注' }}
                  </span>
                  <span class="inline-block whitespace-nowrap rounded-full bg-ink/[0.06] px-2 py-0.5 font-mono text-[9px] text-ink2">
                    {{ alertTypes[alert.alertType] ?? alert.alertType }}
                  </span>
                  <span
                    class="inline-block whitespace-nowrap rounded-full px-2 py-0.5 font-mono text-[9px]"
                    :class="
                      alert.status === 'open'
                        ? 'bg-azure/10 text-azure'
                        : alert.status === 'confirmed'
                          ? 'bg-teal/10 text-teal'
                          : 'bg-ink/[0.06] text-ink3'
                    "
                  >
                    {{ alertStatusText[alert.status] ?? alert.status }}
                  </span>
                  <span class="ml-auto font-mono text-[9px] text-ink3">{{ timeAgo(alert.createdAt) }}</span>
                </div>

                <h3 class="mt-2.5 font-serif text-[15px] font-semibold">{{ alert.title }}</h3>
                <p class="mt-1.5 text-[12px] leading-relaxed text-ink2">{{ alert.summary }}</p>

                <ul v-if="alert.evidence?.length" class="mt-2.5 space-y-1">
                  <li
                    v-for="(e, idx) in alert.evidence"
                    :key="idx"
                    class="rounded-md bg-ink/[0.04] px-2 py-1 font-mono text-[10px] leading-relaxed text-ink2"
                  >
                    证据：{{ e }}
                  </li>
                </ul>

                <p v-if="alert.suggestion" class="mt-2 rounded-md bg-azure/[0.05] px-2 py-1.5 text-[10.5px] leading-relaxed text-azure">
                  建议：{{ alert.suggestion }}
                </p>

                <div class="mt-3 flex flex-wrap items-center gap-x-4 gap-y-1 border-t border-dashed border-ink/15 pt-2.5 font-mono text-[9.5px] text-ink3">
                  <span>置信度 {{ Math.round((alert.confidence ?? 0) * 100) }}%</span>
                  <span>对象 {{ alert.targetType }} / {{ alert.targetId }}</span>
                  <span v-if="alert.userId">用户 {{ userById(alert.userId)?.name ?? alert.userId }}</span>
                  <span>创建于 {{ formatTime(alert.createdAt) }}</span>
                  <span v-if="alert.handledAt">处理于 {{ formatTime(alert.handledAt) }}</span>
                </div>
              </section>

              <!-- 审核记录基本信息 -->
              <section v-if="finding" class="rounded-2xl border border-ink/10 bg-white/75 p-4">
                <div class="flex flex-wrap items-center gap-2">
                  <span
                    class="rounded border px-1.5 py-0.5 font-mono text-[9px] font-semibold"
                    :class="verdictMeta[finding.verdict].cls"
                  >
                    {{ verdictMeta[finding.verdict].label }}
                  </span>
                  <span class="font-mono text-[9px] text-ink3">{{ finding.rule }}</span>
                  <span class="inline-block whitespace-nowrap rounded-full bg-ink/[0.06] px-2 py-0.5 font-mono text-[9px] text-ink2">
                    {{ sceneLabels[finding.scene] ?? finding.scene }}
                  </span>
                  <span class="ml-auto font-mono text-[9px] text-ink3">
                    {{ finding.source === 'llm' ? 'LLM 语义判断' : '规则引擎' }}
                    <template v-if="finding.confidence != null"> · {{ Math.round(finding.confidence * 100) }}%</template>
                  </span>
                </div>

                <h3 class="mt-2.5 font-serif text-[15px] font-semibold">{{ finding.target }}</h3>
                <p class="mt-1.5 text-[12px] leading-relaxed text-ink2">{{ finding.message }}</p>

                <div v-if="finding.content" class="mt-2.5 rounded-xl bg-ink/[0.04] px-3 py-2">
                  <p class="font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">提交内容</p>
                  <pre class="mt-1 whitespace-pre-wrap break-words font-sans text-[11px] leading-relaxed text-ink2">{{
                    finding.content
                  }}</pre>
                </div>

                <p v-if="finding.evidence" class="mt-2 rounded-md bg-ink/[0.04] px-2 py-1 font-mono text-[10px] leading-relaxed text-ink2">
                  证据：「{{ finding.evidence }}」
                </p>
                <p v-if="finding.fix" class="mt-2 rounded-md bg-azure/[0.05] px-2 py-1.5 text-[10.5px] leading-relaxed text-azure">
                  建议：{{ finding.fix }}
                </p>

                <div class="mt-3 flex flex-wrap items-center gap-x-4 gap-y-1 border-t border-dashed border-ink/15 pt-2.5 font-mono text-[9.5px] text-ink3">
                  <span v-if="finding.feedback">
                    {{ finding.feedback === 'false_positive' ? '人工判定：误报' : '人工确认：违规' }}
                  </span>
                  <span v-else>尚未人工复核</span>
                  <span v-if="finding.taskId">任务 {{ finding.taskId }}</span>
                  <span v-if="finding.conversationId">会话 {{ finding.conversationId }}</span>
                  <span v-if="finding.createdAt">创建于 {{ formatTime(finding.createdAt) }}</span>
                </div>
              </section>

              <!-- 议价过程 -->
              <section v-if="context?.task" class="rounded-2xl border border-ink/10 bg-white/75 p-4">
                <div class="flex flex-wrap items-center gap-2">
                  <Gavel :size="14" class="text-azure" />
                  <h3 class="font-serif text-[14.5px] font-semibold">交易 Agent 议价过程</h3>
                  <span class="ml-auto font-mono text-[9px] text-ink3">{{ context.task.id }}</span>
                </div>

                <div class="mt-2.5 grid gap-2 rounded-xl bg-ink/[0.03] p-3 sm:grid-cols-2">
                  <div>
                    <p class="font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">任务</p>
                    <p class="mt-0.5 text-[12px] font-medium text-ink">{{ context.task.title }}</p>
                  </div>
                  <div>
                    <p class="font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">用户原话</p>
                    <p class="mt-0.5 text-[11px] leading-relaxed text-ink2">{{ context.task.rawInput }}</p>
                  </div>
                  <div class="flex flex-wrap gap-x-4 gap-y-1 font-mono text-[10px] text-ink3">
                    <span>买家 {{ userById(context.task.userId ?? '')?.name ?? context.task.userId ?? '未知' }}</span>
                    <span>预算 ¥{{ context.task.budget }}</span>
                    <span>品类 {{ context.task.category }}</span>
                  </div>
                  <div class="flex flex-wrap items-center gap-2 font-mono text-[10px] text-ink3 sm:justify-end">
                    <span class="rounded-full bg-azure/10 px-2 py-0.5 text-azure">
                      {{ taskStatusText[context.task.status] ?? context.task.status }}
                    </span>
                    <span v-if="context.task.orderId">订单 {{ context.task.orderId }}</span>
                  </div>
                </div>

                <ul v-if="context.task.events?.length" class="mt-3 space-y-1.5">
                  <li
                    v-for="e in context.task.events"
                    :key="e.id"
                    class="flex gap-2 text-[10.5px] leading-relaxed text-ink2"
                  >
                    <span class="shrink-0 font-mono text-[9px] text-ink3">{{ e.at }}</span>
                    <span>{{ e.text }}</span>
                  </li>
                </ul>

                <div class="mt-3 space-y-3">
                  <div
                    v-for="lane in context.task.lanes"
                    :key="lane.id"
                    class="rounded-xl border border-azure/12 bg-[#FAFDFF] p-3"
                  >
                    <div class="flex flex-wrap items-center gap-2">
                      <span class="grid h-6 w-6 place-items-center rounded border border-azure/25 font-mono text-[9px] text-azure">
                        {{ lane.id.slice(-1).toUpperCase() }}
                      </span>
                      <div class="min-w-0 flex-1">
                        <p class="truncate text-[11.5px] font-medium text-ink">
                          {{ productById(lane.productId)?.title ?? lane.productId }}
                        </p>
                        <p class="font-mono text-[9px] text-ink3">
                          卖家 {{ userById(lane.sellerId)?.name ?? lane.sellerId }} · {{ lane.rounds }}/{{ lane.maxRounds }} 轮
                        </p>
                      </div>
                      <div class="text-right">
                        <p class="font-mono text-[12px] font-semibold text-ink">¥{{ lane.price }}</p>
                        <p class="font-mono text-[9px] text-ink3">
                          {{ laneStatusText[lane.status] ?? lane.status }} · 挂牌 ¥{{ lane.startPrice }} / 目标 ¥{{ lane.target }}
                        </p>
                      </div>
                    </div>

                    <ul v-if="lane.messages?.length" class="mt-2.5 space-y-2 border-t border-dashed border-ink/15 pt-2.5">
                      <li
                        v-for="m in lane.messages"
                        :key="m.id"
                        class="rounded-lg border px-2.5 py-2"
                        :class="
                          m.from === 'agent'
                            ? 'border-azure/18 bg-azure/[0.06]'
                            : 'border-ink/10 bg-white/80'
                        "
                      >
                        <div class="flex flex-wrap items-center gap-2 font-mono text-[9px] text-ink3">
                          <Bot v-if="m.from === 'agent'" :size="10" />
                          <CircleDot v-else :size="10" />
                          <span class="font-semibold text-ink2">
                            {{ m.from === 'agent' ? '交易 Agent · 小谦' : '卖家 Agent' }}
                          </span>
                          <span v-if="m.price" class="text-azure">报价 ¥{{ m.price }}</span>
                          <span class="ml-auto">{{ m.at }}</span>
                        </div>
                        <p class="mt-1 text-[11px] leading-relaxed text-ink2">{{ m.text }}</p>
                        <p
                          v-if="m.verdict && m.verdict !== 'pass'"
                          class="mt-1 rounded-md border px-1.5 py-1 text-[9.5px] leading-snug"
                          :class="verdictMeta[m.verdict].cls"
                        >
                          {{ m.checkNote }}
                        </p>
                        <p v-else-if="m.checkNote" class="mt-1 font-mono text-[9px] text-teal/80">
                          {{ m.checkNote }}
                        </p>
                      </li>
                    </ul>
                    <p v-else class="mt-2 border-t border-dashed border-ink/15 pt-2.5 text-[10.5px] text-ink3">
                      该路尚未产生议价消息。
                    </p>
                  </div>
                  <p v-if="!context.task.lanes?.length" class="text-[10.5px] text-ink3">
                    该任务尚未生成议价路线（可能仍在检索或候选不足）。
                  </p>
                </div>
              </section>

              <!-- 商品 -->
              <section v-if="context?.product" class="rounded-2xl border border-ink/10 bg-white/75 p-4">
                <div class="flex items-center gap-2">
                  <Package :size="14" class="text-azure" />
                  <h3 class="font-serif text-[14.5px] font-semibold">商品信息</h3>
                  <span class="ml-auto font-mono text-[9px] text-ink3">{{ context.product.id }}</span>
                </div>
                <h4 class="mt-2 font-serif text-[13.5px] font-semibold">{{ context.product.title }}</h4>
                <p class="mt-1.5 whitespace-pre-wrap text-[11.5px] leading-relaxed text-ink2">{{ context.product.desc }}</p>
                <div class="mt-2 flex flex-wrap gap-x-4 gap-y-1 font-mono text-[10px] text-ink3">
                  <span>价格 ¥{{ context.product.price }}</span>
                  <span>成色 {{ context.product.condition }}</span>
                  <span>分类 {{ context.product.category }}</span>
                  <span>校区 {{ context.product.campus }}</span>
                  <span>状态 {{ context.product.status }}</span>
                  <span>卖家 {{ userById(context.product.sellerId)?.name ?? context.product.sellerId }}</span>
                </div>
                <div v-if="context.product.images?.length" class="mt-3 flex flex-wrap gap-2">
                  <img
                    v-for="img in context.product.images"
                    :key="img.objectKey"
                    :src="img.thumbUrl || img.url"
                    alt="商品图"
                    class="h-16 w-20 rounded-lg border border-ink/10 object-cover"
                  />
                </div>
              </section>

              <!-- 帖子 -->
              <section v-if="context?.post" class="rounded-2xl border border-ink/10 bg-white/75 p-4">
                <div class="flex items-center gap-2">
                  <MessageCircle :size="14" class="text-azure" />
                  <h3 class="font-serif text-[14.5px] font-semibold">广场帖子</h3>
                  <span class="ml-auto font-mono text-[9px] text-ink3">{{ context.post.id }}</span>
                </div>
                <h4 class="mt-2 font-serif text-[13.5px] font-semibold">{{ context.post.title }}</h4>
                <p class="mt-1.5 whitespace-pre-wrap text-[11.5px] leading-relaxed text-ink2">{{ context.post.body }}</p>
                <div class="mt-2 flex flex-wrap gap-x-4 gap-y-1 font-mono text-[10px] text-ink3">
                  <span>话题 {{ context.post.topic }}</span>
                  <span>作者 {{ userById(context.post.userId)?.name ?? context.post.userId }}</span>
                  <span>{{ formatTime(context.post.createdAt) }}</span>
                </div>
                <div v-if="context.post.media?.length" class="mt-3 flex flex-wrap gap-2">
                  <template v-for="(m, idx) in context.post.media" :key="idx">
                    <img
                      v-if="m.type === 'image'"
                      :src="m.thumbUrl || m.url"
                      alt="帖子图片"
                      class="h-16 w-20 rounded-lg border border-ink/10 object-cover"
                    />
                    <video v-else :src="m.url" controls class="h-20 w-32 rounded-lg border border-ink/10" />
                  </template>
                </div>
              </section>

              <!-- 订单 -->
              <section v-if="context?.order" class="rounded-2xl border border-ink/10 bg-white/75 p-4">
                <div class="flex items-center gap-2">
                  <ShieldCheck :size="14" class="text-azure" />
                  <h3 class="font-serif text-[14.5px] font-semibold">订单信息</h3>
                  <span class="ml-auto font-mono text-[9px] text-ink3">{{ context.order.id }}</span>
                </div>
                <div class="mt-2 grid gap-1.5 font-mono text-[10px] text-ink3 sm:grid-cols-2">
                  <span>商品 {{ productById(context.order.productId)?.title ?? context.order.productId }}</span>
                  <span>金额 ¥{{ context.order.price }} · {{ context.order.status }}</span>
                  <span>买家 {{ userById(context.order.buyerId)?.name ?? context.order.buyerId }}</span>
                  <span>卖家 {{ userById(context.order.sellerId)?.name ?? context.order.sellerId }}</span>
                  <span>方式 {{ context.order.method }} · {{ context.order.location }}</span>
                  <span v-if="context.order.disputed" class="text-azure">已进入纠纷状态</span>
                </div>
                <p v-if="context.order.note" class="mt-2 rounded-lg bg-ink/[0.04] px-2.5 py-1.5 text-[11px] leading-relaxed text-ink2">
                  {{ context.order.note }}
                </p>
              </section>

              <!-- 私聊会话 -->
              <section v-if="context?.conversation" class="rounded-2xl border border-ink/10 bg-white/75 p-4">
                <div class="flex items-center gap-2">
                  <MessageCircle :size="14" class="text-azure" />
                  <h3 class="font-serif text-[14.5px] font-semibold">私聊会话</h3>
                  <span class="ml-auto font-mono text-[9px] text-ink3">{{ context.conversation.id }}</span>
                </div>
                <div class="mt-2 flex flex-wrap gap-x-4 gap-y-1 font-mono text-[10px] text-ink3">
                  <span>买家 {{ userById(context.conversation.buyerId)?.name ?? context.conversation.buyerId }}</span>
                  <span>卖家 {{ userById(context.conversation.sellerId)?.name ?? context.conversation.sellerId }}</span>
                  <span v-if="context.conversation.productId">
                    商品 {{ productById(context.conversation.productId)?.title ?? context.conversation.productId }}
                  </span>
                </div>
                <ul v-if="context.conversation.messages?.length" class="mt-3 space-y-2">
                  <li
                    v-for="(m, idx) in context.conversation.messages"
                    :key="idx"
                    class="rounded-lg border border-ink/10 bg-white/80 px-2.5 py-2"
                  >
                    <div class="flex items-center gap-2 font-mono text-[9px] text-ink3">
                      <span class="font-semibold text-ink2">{{ m.speaker }}</span>
                      <span v-if="m.senderId">{{ userById(m.senderId)?.name ?? m.senderId }}</span>
                      <span class="ml-auto">{{ m.time }}</span>
                    </div>
                    <p class="mt-1 text-[11px] leading-relaxed text-ink2">{{ m.text }}</p>
                  </li>
                </ul>
                <p v-else class="mt-2 text-[10.5px] text-ink3">该会话暂无消息。</p>
              </section>

              <div
                v-if="(alert || finding) && !hasContext"
                class="rounded-2xl border border-dashed border-ink/20 bg-white/50 px-4 py-6 text-center text-[11px] text-ink3"
              >
                <TriangleAlert :size="16" class="mx-auto mb-2 text-ink3" />
                未找到可展示的关联对象上下文（可能已删除，或该记录仅包含预检信息）。
              </div>
            </template>
          </div>

          <footer class="border-t border-azure/10 bg-white/60 px-5 py-3">
            <p class="text-[10px] leading-relaxed text-ink3">
              详情仅用于人工复核与反馈回流，不会修改任务、订单或用户状态。
            </p>
          </footer>
        </aside>
      </div>
    </Transition>
  </Teleport>
</template>
