import { computed, reactive, ref } from 'vue'
import { defineStore } from 'pinia'
import type {
  AgentTask,
  ModerationFinding,
  NegotiationLane,
  Order,
  SellerNegotiation,
  Verdict,
} from '@/types'
import { useMarketStore } from '@/stores/market'
import { openAgentStream, type AgentStream, type ConnectionState } from '@/api/agentStream'
import { useErrorStore } from '@/stores/error'
import { api } from '@/api'

/* ------------------------------------------------------------------ 纯常量（无状态） */

export const statusMeta: Record<
  AgentTask['status'],
  { label: string; tone: 'blue' | 'teal' | 'cyan' | 'ink'; hint: string }
> = {
  clarifying: { label: '待澄清', tone: 'cyan', hint: '还需要你回答 1–2 个问题' },
  searching: { label: '检索中', tone: 'blue', hint: '正在召回并过滤候选' },
  negotiating: { label: '议价中', tone: 'blue', hint: '3 路并行议价进行中' },
  awaiting: { label: '待确认', tone: 'teal', hint: '已谈到合适价格，等你点头' },
  done: { label: '已完成', tone: 'ink', hint: '订单已生成' },
  failed: { label: '已降级', tone: 'cyan', hint: '未谈成，已给出建议价' },
}

/** 根据“未找到商品”的任务生成发布求购页的预填参数：优先使用 Agent 起草的求购草稿 */
export function wantedPrefillQuery(task: AgentTask): Record<string, string> {
  const draft = task.wantedDraft
  if (draft?.title) {
    return {
      task: task.id,
      title: (draft.title ?? '').slice(0, 30),
      budget: String(draft.budget ?? task.budget ?? ''),
      desc: (draft.desc ?? '').slice(0, 300),
      category: draft.category ?? task.category,
      deadline: draft.deadline ?? '一周内',
    }
  }
  const itemNeed = task.needs.find((n) => n.key === 'item')?.value ?? ''
  const itemName = itemNeed.replace(/（[^）]*）/g, '').trim()
  const generic = !itemName || itemName === '闲置物品'
  const title = (generic ? (task.rawInput.split(/[，,。]/)[0] ?? '') : itemName).trim().slice(0, 30)
  const deadlineMap: Record<string, string> = { 今天内: '三天内', 明天内: '三天内', 月底前: '两周内' }
  const deadline = task.deadline.includes('周') ? '一周内' : (deadlineMap[task.deadline] ?? '一周内')
  const desc = `小谦按「${task.rawInput}」检索在售商品，暂未找到匹配货源，希望通过求购找到合适的同学。预算 ¥${task.budget}，${task.deadline}需要。`
  return {
    task: task.id,
    title,
    budget: String(task.budget ?? ''),
    desc: desc.slice(0, 300),
    category: task.category,
    deadline,
  }
}

export const verdictMeta: Record<Verdict, { label: string; cls: string }> = {
  pass: { label: 'PASS', cls: 'border-teal/30 bg-teal/[0.08] text-teal' },
  suggest: { label: 'SUGGEST', cls: 'border-cyan/30 bg-cyan/[0.08] text-cyan' },
  block: { label: 'BLOCK', cls: 'border-azure/30 bg-azure/[0.08] text-azure' },
}

const phoneRe = /1[3-9]\d{9}/

/** 本地兜底规则：网络未返回时先给出即时反馈，服务端仍是最终裁决者 */
function localCheckPublish(input: { title: string; desc: string; condition: string }): ModerationFinding[] {
  const findings: ModerationFinding[] = []
  const text = `${input.title} ${input.desc}`
  const push = (verdict: Verdict, rule: string, message: string, fix?: string) =>
    findings.push({
      id: `f-${findings.length + 1}`,
      verdict,
      scene: 'publish',
      rule,
      target: input.title.slice(0, 18) || '未命名商品',
      message,
      fix,
    })

  if (/代考|代写|代课|论文代/.test(text)) {
    push('block', 'R-101 违禁品类', '命中「代考代写」，属于校园违禁品类，不允许发布。')
  }
  if (/校园卡|学生证|出借|租借证件/.test(text)) {
    push('block', 'R-101 违禁品类', '证件出借存在身份冒用风险，不允许发布。')
  }
  if (/电动车|电池|大功率|电热锅|烟|酒|处方药/.test(text)) {
    push('block', 'R-101 违禁品类', '命中宿舍安全/管控品类，建议改为同功能合规替代品。')
  }
  if (/微信|加v|加V|qq|QQ|转账|私下|扫码/.test(text)) {
    push('block', 'R-102 站外交易', '描述中出现站外联系方式或私下转账引导。', '删除联系方式，改用平台内「私聊」与「立即购买」。')
  }
  if (/全网最低|最便宜|第一|绝对|永不/.test(text)) {
    push('suggest', 'R-201 绝对化用语', '标题/描述含绝对化用语，容易被举报且不利于信任。', '「全网最低」→「校内自提价」；「绝对全新」→「九成新，细节见图」。')
  }
  if (/几乎全新|全新/.test(input.condition) && /裂纹|划痕|磕碰|掉漆|亮点|坏点/.test(input.desc)) {
    push('suggest', 'R-202 图文一致性', `成色写「${input.condition}」，但描述提到了瑕疵，两者不一致。`, '补充瑕疵特写图，或把成色改为「八成新」。')
  }
  if (phoneRe.test(text)) {
    push('suggest', 'R-203 隐私信息', '描述中出现手机号，存在隐私泄露风险。', '删除号码，改用平台内私聊沟通。')
  }
  if (!findings.length) {
    push('pass', '全部规则通过', '未发现违禁品类、站外交易或图文不一致问题。')
  }
  return findings
}

function localCheckChat(text: string): ModerationFinding | undefined {
  if (/微信|加v|加V|扫码|私下|转账|红包|代付/.test(text)) {
    return {
      id: `chat-${Date.now()}`,
      verdict: 'suggest',
      scene: 'chat',
      rule: 'R-204 交易沟通',
      target: '当前输入',
      message: '平台内沟通可保留议价与交易凭证，建议不要引导到站外。',
      fix: '「加微信转账」→「我们在平台内确认，约在图书馆面交」。',
    }
  }
  if (/代考|代写|校园卡|学生证/.test(text)) {
    return {
      id: `chat-${Date.now()}`,
      verdict: 'block',
      scene: 'chat',
      rule: 'R-101 违禁品类',
      target: '当前输入',
      message: '该内容涉及校园违禁事项，不会进入聊天记录。',
      fix: '请修改为正常交易沟通。',
    }
  }
  return undefined
}

/* ------------------------------------------------------------------ 商店 */

export const useAgentStore = defineStore('agent', () => {
  const market = useMarketStore()
  const errors = useErrorStore()

  const state = reactive({
    tasks: [] as AgentTask[],
  })

  /** 卖家视角：自己商品正在被小谦议价的记录 */
  const sellerDeals = ref<SellerNegotiation[]>([])

  const loaded = ref(false)
  const connection = ref<ConnectionState>('idle')
  const reconnectAttempt = ref(0)
  const lostAt = ref<string | null>(null)

  let stream: AgentStream | undefined
  let loopPromise: Promise<void> | undefined
  let recoveredOnce = false

  const taskById = (id: string) => state.tasks.find((t) => t.id === id)

  const processingTasks = computed(() =>
    state.tasks.filter((t) => ['clarifying', 'searching', 'negotiating'].includes(t.status)),
  )

  const awaitingTasks = computed(() => state.tasks.filter((t) => t.status === 'awaiting'))

  const agentStats = computed(() => ({
    active: processingTasks.value.length,
    pending: awaitingTasks.value.length,
    saved: state.tasks.reduce((sum, t) => sum + (t.savings ?? 0), 0),
  }))

  const connectionLabel = computed(() => {
    switch (connection.value) {
      case 'lost':
        return '连接丢失'
      case 'reconnecting':
        return `连接丢失 · 正在重连（第 ${reconnectAttempt.value} 次）`
      default:
        return ''
    }
  })

  const bestLane = (task: AgentTask): NegotiationLane | undefined => {
    if (task.recommendedLaneId) return task.lanes.find((l) => l.id === task.recommendedLaneId)
    return [...task.lanes].filter((l) => l.price > 0).sort((a, b) => a.price - b.price)[0]
  }

  const laneProduct = (lane: NegotiationLane) => market.productById(lane.productId)

  /* ---------------------------------------------------------------- 任务同步 */

  function upsertTask(task: AgentTask) {
    const index = state.tasks.findIndex((t) => t.id === task.id)
    if (index >= 0) state.tasks.splice(index, 1, task)
    else state.tasks = [task, ...state.tasks]
  }

  async function loadTasks() {
    const result = await api.agentTasks()
    state.tasks = result.items
    loaded.value = true
  }

  async function loadSellerNegotiations() {
    try {
      const result = await api.sellerNegotiations()
      sellerDeals.value = result.items
    } catch (error) {
      errors.report(error, 'agent:sellerNegotiations')
    }
  }

  /* ---------------------------------------------------------------- 实时流 */

  function ensureAgentLoop(): Promise<void> {
    if (loopPromise) return loopPromise
    loopPromise = (async () => {
      try {
        await loadTasks()
      } catch (error) {
        errors.report(error, 'agent:loadTasks')
      }
      await loadSellerNegotiations()
      if (stream) return
      stream = openAgentStream(undefined, {
        onStatus(status, attempt) {
          connection.value = status
          reconnectAttempt.value = attempt
          if (status === 'lost') {
            lostAt.value = new Date().toISOString()
            if (recoveredOnce) market.toast('与实时流的连接已丢失，正在重连', 'warn')
            return
          }
          if (status === 'open') {
            if (recoveredOnce) {
              market.toast('连接已恢复，实时议价继续')
              void loadTasks()
            }
            recoveredOnce = recoveredOnce || lostAt.value !== null
            lostAt.value = null
          }
        },
        onEvent(event) {
          const data = event.data as { tasks?: AgentTask[]; task?: AgentTask } | AgentTask | undefined
          if (event.type === 'snapshot') {
            const snapshot = data as { tasks?: AgentTask[]; task?: AgentTask } | undefined
            if (snapshot?.tasks) {
              state.tasks = snapshot.tasks
              loaded.value = true
            } else if (snapshot?.task && snapshot.task.id) {
              upsertTask(snapshot.task)
            }
            return
          }
          if (event.type === 'seller.updated') {
            void loadSellerNegotiations()
            return
          }
          if (event.type === 'task.updated') {
            const task = data as AgentTask
            if (task && task.id) upsertTask(task)
          }
        },
      })
    })()
    return loopPromise
  }

  /** 切换账号或退出登录时断开实时流并清空任务 */
  function reset() {
    stream?.close()
    stream = undefined
    loopPromise = undefined
    state.tasks = []
    sellerDeals.value = []
    loaded.value = false
    connection.value = 'idle'
    reconnectAttempt.value = 0
    recoveredOnce = false
    lostAt.value = null
  }

  /* ---------------------------------------------------------------- 任务操作 */

  async function createTask(rawInput: string): Promise<AgentTask> {
    const result = await api.createTask(rawInput)
    const task = result.task
    upsertTask(task)
    market.toast(task.questions.length ? '小谦已拆好需求，先回答 2 个小问题' : '小谦已开始检索候选')
    return task
  }

  async function answerQuestion(taskId: string, questionId: string, answer: string) {
    const result = await api.answerTask(taskId, [{ questionId, answer }])
    upsertTask(result.task)
    return result.task
  }

  async function confirmTask(taskId: string): Promise<Order | undefined> {
    const result = await api.confirmTask(taskId)
    const order = result.order
    market.state.orders = [order, ...market.state.orders]
    const task = taskById(taskId)
    if (task) {
      task.orderId = order.id
      task.status = 'done'
      task.progress = 100
    }
    market.toast('订单已生成，去订单详情跟进')
    void market.refreshStats()
    return order
  }

  async function abortTask(taskId: string) {
    const result = await api.abortTask(taskId)
    upsertTask(result.task)
    market.toast('任务已取消', 'warn')
    return result.task
  }

  async function patchTask(taskId: string, input: { budget?: number; deadline?: string }) {
    const result = await api.patchTask(taskId, input)
    upsertTask(result.task)
    market.toast('预算已调整，小谦重新开始检索')
    return result.task
  }

  async function restartTask(taskId: string, rawInput: string) {
    const result = await api.restartTask(taskId, rawInput)
    upsertTask(result.task)
    market.toast(
      result.task.questions.length
        ? '要求已更新，小谦还需要你确认几个问题'
        : '已按新要求重新开始议价',
    )
    return result.task
  }

  async function decideWanted(taskId: string, publish: boolean) {
    const result = await api.decideWanted(taskId, publish)
    upsertTask(result.task)
    return result.task
  }

  /* ---------------------------------------------------------------- 审核 Agent（同步预检 + 服务端异步校验） */

  const publishCache = reactive<Record<string, ModerationFinding[]>>({})
  let publishTimer: number | undefined

  function checkPublish(input: { title: string; desc: string; condition: string }): ModerationFinding[] {
    const key = `${input.title}\u0001${input.desc}\u0001${input.condition}`
    window.clearTimeout(publishTimer)
    publishTimer = window.setTimeout(async () => {
      try {
        const result = await api.publishCheck({
          title: input.title,
          desc: input.desc,
          condition: input.condition,
          category: '数码',
          price: 0,
        })
        publishCache[key] = result.findings
      } catch (error) {
        errors.report(error, 'agent:publishCheck')
      }
    }, 400)
    return publishCache[key] ?? localCheckPublish(input)
  }

  const chatCache = reactive<Record<string, ModerationFinding | null>>({})
  let chatTimer: number | undefined

  function checkChat(text: string): ModerationFinding | undefined {
    const key = text.trim()
    if (!key) return undefined
    window.clearTimeout(chatTimer)
    chatTimer = window.setTimeout(async () => {
      try {
        const result = await api.chatCheck(key)
        const finding = result.finding as ModerationFinding
        chatCache[key] = finding && finding.id ? finding : null
      } catch (error) {
        errors.report(error, 'agent:chatCheck')
      }
    }, 300)
    const cached = chatCache[key]
    if (cached !== undefined) return cached ?? undefined
    return localCheckChat(text)
  }

  return {
    state,
    loaded,
    sellerDeals,
    connectionLabel,
    processingTasks,
    awaitingTasks,
    agentStats,
    taskById,
    bestLane,
    laneProduct,
    ensureAgentLoop,
    reset,
    createTask,
    loadSellerNegotiations,
    answerQuestion,
    confirmTask,
    abortTask,
    patchTask,
    restartTask,
    decideWanted,
    checkPublish,
    checkChat,
  }
})
