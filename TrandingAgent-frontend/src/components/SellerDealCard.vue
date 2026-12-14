<script setup lang="ts">
import { computed } from 'vue'
import { Bot } from 'lucide-vue-next'
import type { SellerNegotiation } from '@/types'
import Avatar from '@/components/Avatar.vue'
import ProductArt from '@/components/ProductArt.vue'
import { money, useMarketStore } from '@/stores/market'

const props = defineProps<{ deal: SellerNegotiation }>()
const market = useMarketStore()
const { productById, userById } = market

const product = computed(() => productById(props.deal.productId))
const buyer = computed(() => userById(props.deal.buyerId))
const saved = computed(() => Math.max(0, props.deal.startPrice - props.deal.price))

const statusText: Record<string, string> = {
  queued: '排队中',
  running: '议价中',
  won: '已成交',
  backup: '降级备选',
  lost: '已放弃',
  blocked: '已拦截',
}
const statusCls: Record<string, string> = {
  queued: 'text-ink3',
  running: 'text-azure',
  won: 'text-teal',
  backup: 'text-cyan',
  lost: 'text-ink3',
  blocked: 'text-azure',
}
</script>

<template>
  <article class="hud-panel flex flex-col overflow-hidden">
    <header class="flex items-start gap-2.5 border-b border-azure/10 bg-white/55 px-4 py-3">
      <div class="h-10 w-12 shrink-0 overflow-hidden rounded-md border border-azure/15">
        <ProductArt v-if="product" :product="product" />
      </div>
      <div class="min-w-0 flex-1">
        <div class="flex items-center gap-2">
          <p class="min-w-0 flex-1 truncate font-serif text-[12px] font-semibold">{{ product?.title ?? '商品已下架' }}</p>
          <span class="shrink-0 font-mono text-[9px]" :class="statusCls[deal.status]">{{ statusText[deal.status] }}</span>
        </div>
        <p class="mt-1 flex items-center gap-1.5 font-mono text-[9px] text-ink3">
          <Avatar :user="buyer" size="xs" />
          {{ buyer?.name ?? '买家' }} 委托小谦代谈
        </p>
      </div>
    </header>

    <div class="flex items-end gap-2 px-4 py-2.5">
      <span class="num-display text-[20px] font-semibold" :class="deal.status === 'won' ? 'text-teal' : 'text-ink'">
        ¥{{ money(deal.price) }}
      </span>
      <span class="mb-0.5 font-mono text-[10px] text-ink3 line-through">¥{{ money(deal.startPrice) }}</span>
      <span class="ml-auto font-mono text-[9px] text-ink3">{{ deal.rounds }}/{{ deal.maxRounds }} 轮</span>
    </div>

    <div class="no-bar max-h-[230px] min-h-[120px] flex-1 space-y-1.5 overflow-y-auto px-3 pb-2">
      <div
        v-for="m in deal.messages"
        :key="m.id"
        class="flex"
        :class="m.from === 'seller' ? 'justify-end' : 'justify-start'"
      >
        <div
          class="max-w-[86%] rounded-xl border px-2.5 py-1.5 text-[10.5px] leading-relaxed"
          :class="m.from === 'seller' ? 'border-teal/20 bg-teal/[0.06] text-ink2' : 'border-azure/15 bg-white/70 text-ink2'"
        >
          <div class="mb-0.5 flex items-center gap-1 font-mono text-[8px] text-ink3">
            <Bot :size="8" />
            {{ m.from === 'seller' ? '卖家 Agent' : '小谦 · 买家 Agent' }}
            <span class="ml-auto">{{ m.at }}</span>
          </div>
          <p>{{ m.text }}</p>
          <p v-if="m.price" class="mt-0.5 font-mono text-[9px] text-azure">报价 ¥{{ money(m.price) }}</p>
        </div>
      </div>
      <p v-if="!deal.messages.length" class="py-4 text-center text-[10.5px] text-ink3">小谦还没有出价</p>
    </div>

    <div class="flex items-center justify-between border-t border-azure/10 px-4 py-2">
      <span class="font-mono text-[9px] text-ink3">
        {{ deal.status === 'won' ? `已让价 ¥${money(saved)}` : 'Agent 正在替你谈判' }}
      </span>
      <router-link :to="`/product/${deal.productId}`" class="font-mono text-[9px] text-azure">查看商品</router-link>
    </div>
  </article>
</template>
