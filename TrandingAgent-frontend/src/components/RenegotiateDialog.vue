<script setup lang="ts">
import { ref, watch } from 'vue'
import { RefreshCcw, X } from 'lucide-vue-next'
import type { AgentTask } from '@/types'
import { useAgentStore } from '@/stores/agent'
import { useMarketStore } from '@/stores/market'

const props = defineProps<{ open: boolean; task?: AgentTask }>()
const emit = defineEmits<{ (e: 'close'): void }>()

const agent = useAgentStore()
const market = useMarketStore()
const input = ref('')
const busy = ref(false)

watch(
  () => [props.open, props.task?.id] as const,
  ([open]) => {
    if (open) input.value = props.task?.rawInput ?? ''
  },
  { immediate: true },
)

async function submit() {
  const task = props.task
  if (!task || busy.value) return
  const raw = input.value.trim()
  if (!raw) {
    market.toast('先用一句话说清要买什么', 'warn')
    return
  }
  busy.value = true
  try {
    await agent.restartTask(task.id, raw)
    emit('close')
  } catch (error) {
    market.toast(error instanceof Error ? error.message : '重新议价失败，请稍后重试', 'warn')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <Teleport to="body">
    <div v-if="open" class="fixed inset-0 z-[70] grid place-items-center px-4">
      <div class="absolute inset-0 bg-ink/30 backdrop-blur-[2px]" @click="$emit('close')" />
      <div class="relative w-full max-w-[480px] rounded-2xl border border-azure/20 bg-[#F4F9FF] p-5 shadow-2xl">
        <div class="flex items-start gap-3">
          <span class="mt-0.5 grid h-8 w-8 place-items-center rounded-lg border border-azure/25 bg-white/70 text-azure">
            <RefreshCcw :size="16" />
          </span>
          <div class="min-w-0 flex-1">
            <h2 class="font-display text-[15px] font-semibold">修改要求，重新议价</h2>
            <p class="mt-0.5 font-mono text-[9px] uppercase tracking-[0.16em] text-ink3">
              重置三路候选与议价记录 · 不会写入买卖双方聊天
            </p>
          </div>
          <button class="rounded-md p-1 text-ink3 transition hover:bg-white hover:text-ink" aria-label="关闭" @click="$emit('close')">
            <X :size="16" />
          </button>
        </div>

        <label class="mt-4 block font-mono text-[10px] uppercase tracking-wider text-ink3">新的需求</label>
        <textarea
          v-model="input"
          rows="3"
          class="mt-1.5 w-full resize-none rounded-xl border border-azure/20 bg-white/80 px-3 py-2.5 text-[12.5px] leading-relaxed text-ink outline-none transition focus:border-azure/50"
          placeholder="例如：收一台 27 寸显示器，预算 1000，九成新，东校区面交"
        />
        <p class="mt-2 text-[10.5px] leading-relaxed text-ink3">
          预算、成色、地点都写在这句话里。提交后小谦会重新拆需求、召回候选并开 3 路议价，原议价记录会清空。
        </p>

        <div class="mt-4 flex justify-end gap-2">
          <button class="btn btn-sm" :disabled="busy" @click="$emit('close')">再想想</button>
          <button class="btn btn-sm btn-primary" :disabled="busy" @click="submit">
            <RefreshCcw :size="12" :class="busy ? 'animate-spin' : ''" />
            {{ busy ? '正在重置…' : '重新议价' }}
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
