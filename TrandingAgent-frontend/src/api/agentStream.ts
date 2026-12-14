/**
 * 小谦实时流传输层：对接后端 SSE。
 *
 * 事件：
 * - snapshot：连接建立后的全量任务快照
 * - task.updated：任务（含议价路线与消息）增量更新
 * - ping：15s 心跳
 *
 * 断线语义：lost → reconnecting → open，UI 据此提示「连接丢失」与重连次数。
 */

import { streamUrl } from '@/api/http'

export type ConnectionState = 'idle' | 'connecting' | 'open' | 'lost' | 'reconnecting' | 'closed'

export interface StreamEvent {
  type: string
  data?: unknown
}

export interface AgentStreamHandlers {
  onStatus: (status: ConnectionState, attempt: number) => void
  onEvent: (event: StreamEvent) => void
}

export interface AgentStream {
  close: () => void
  drop: () => void
}

const STREAM_EVENTS = ['snapshot', 'task.updated', 'task.status', 'lane.round', 'task.settled', 'task.failed', 'task.done'] as const

export function openAgentStream(taskId: string | undefined, { onStatus, onEvent }: AgentStreamHandlers): AgentStream {
  let source: EventSource | undefined
  let retryTimer: number | undefined
  let attempt = 0
  let closed = false

  const url = streamUrl(taskId)

  const teardown = () => {
    source?.close()
    source = undefined
    window.clearTimeout(retryTimer)
  }

  const scheduleReconnect = () => {
    if (closed) return
    attempt += 1
    const delay = Math.min(8000, 800 * 2 ** (attempt - 1))
    onStatus('reconnecting', attempt)
    retryTimer = window.setTimeout(connect, delay)
  }

  const connect = () => {
    if (closed) return
    onStatus('connecting', attempt)
    source = new EventSource(url)

    source.onopen = () => {
      attempt = 0
      onStatus('open', attempt)
    }

    source.onerror = () => {
      teardown()
      onStatus('lost', attempt)
      scheduleReconnect()
    }

    for (const type of STREAM_EVENTS) {
      source.addEventListener(type, (event) => {
        const message = event as MessageEvent<string>
        try {
          onEvent({ type, data: JSON.parse(message.data) as unknown })
        } catch {
          /* 单条脏报文不打断整条流 */
        }
      })
    }

    source.addEventListener('ping', () => {
      /* 心跳仅用于保活 */
    })
  }

  connect()

  return {
    close() {
      closed = true
      teardown()
      onStatus('closed', attempt)
    },
    drop() {
      teardown()
      onStatus('lost', attempt)
      scheduleReconnect()
    },
  }
}
