<script setup lang="ts">
import { computed, ref } from 'vue'
import { Ban, Eye, Loader2, Search, UserCheck } from 'lucide-vue-next'
import AppModal from '@/components/AppModal.vue'
import Avatar from '@/components/Avatar.vue'
import { api } from '@/api'
import type { AdminUserProfile, User } from '@/types'
import { useMarketStore } from '@/stores/market'
const market = useMarketStore()
const { approveUser, banUser, state, toast, unbanUser } = market

const keyword = ref('')
const scope = ref<'全部' | '已实名' | '待审核'>('全部')

const list = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return state.users.filter((u) => {
    if (scope.value === '已实名' && !u.verified) return false
    if (scope.value === '待审核' && u.verified) return false
    if (kw && !`${u.name}${u.college}${u.id}`.toLowerCase().includes(kw)) return false
    return true
  })
})

const pendingCount = computed(() => state.users.filter((u) => !u.verified).length)
const bannedCount = computed(() => state.users.filter((u) => u.banned).length)

async function approve(id: string) {
  try {
    await approveUser(id)
  } catch (error) {
    toast(error instanceof Error ? error.message : '操作失败，请稍后重试', 'warn')
  }
}

async function toggleBan(id: string) {
  const user = state.users.find((u) => u.id === id)
  if (!user) return
  try {
    if (user.banned) await unbanUser(id)
    else await banUser(id)
  } catch (error) {
    toast(error instanceof Error ? error.message : '操作失败，请稍后重试', 'warn')
  }
}

/* ---------------------------------------------------------------- 用户详情 / 画像 */
const detailOpen = ref(false)
const detailUser = ref<User | null>(null)
const profile = ref<AdminUserProfile | null>(null)
const profileLoading = ref(false)

async function openDetail(user: User) {
  detailUser.value = user
  detailOpen.value = true
  profile.value = null
  profileLoading.value = true
  try {
    profile.value = await api.adminUserProfile(user.id)
  } catch (error) {
    toast(error instanceof Error ? error.message : '画像加载失败', 'warn')
  } finally {
    profileLoading.value = false
  }
}

function formatTime(value?: string | null) {
  if (!value) return '暂无活跃记录'
  return value.replace('T', ' ').slice(0, 16)
}
</script>

<template>
  <div class="space-y-4">
    <div class="grid gap-3 sm:grid-cols-3">
      <div class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-4">
        <p class="font-mono text-[9px] uppercase tracking-[0.18em] text-ink3">总用户</p>
        <p class="mt-2 display text-[24px] font-semibold leading-none">{{ state.users.length }}</p>
      </div>
      <div class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-4">
        <p class="font-mono text-[9px] uppercase tracking-[0.18em] text-ink3">待审核实名</p>
        <p class="mt-2 display text-[24px] font-semibold leading-none text-[#0A6E8A]">{{ pendingCount }}</p>
      </div>
      <div class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-4">
        <p class="font-mono text-[9px] uppercase tracking-[0.18em] text-ink3">已封禁</p>
        <p class="mt-2 display text-[24px] font-semibold leading-none text-azure">{{ bannedCount }}</p>
      </div>
    </div>

    <div class="flex flex-wrap items-center gap-3 rounded-2xl border border-ink/10 bg-[#F7FBFF] p-3">
      <div class="relative min-w-[180px] flex-1">
        <Search :size="13" class="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-ink3" />
        <input
          v-model="keyword"
          class="w-full rounded-full border border-ink/15 bg-haze/70 py-2 pl-8 pr-3 text-[12px] outline-none focus:border-ink/35 focus:bg-white"
          placeholder="搜索昵称 / 学院 / 用户 ID"
        />
      </div>
      <div class="flex gap-1.5">
        <button
          v-for="s in (['全部', '已实名', '待审核'] as const)"
          :key="s"
          class="chip !px-3 !py-1 !text-[11.5px]"
          :class="{ 'chip-on': scope === s }"
          @click="scope = s"
        >
          {{ s }}
        </button>
      </div>
      <span class="ml-auto font-mono text-[10px] text-ink3">{{ list.length }} / {{ state.users.length }}</span>
    </div>

    <div class="overflow-hidden rounded-2xl border border-ink/10 bg-[#F7FBFF]">
      <div class="overflow-x-auto">
        <table class="w-full min-w-[760px]">
          <thead>
            <tr>
              <th class="table-head">用户</th>
              <th class="table-head">学院 / 年级</th>
              <th class="table-head">信用</th>
              <th class="table-head">成交</th>
              <th class="table-head">实名</th>
              <th class="table-head">状态</th>
              <th class="table-head text-right">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="u in list" :key="u.id" class="transition hover:bg-haze2/40">
              <td class="table-cell">
                <div class="flex items-center gap-2.5">
                  <Avatar :user="u" size="sm" />
                  <div>
                    <p class="text-[12.5px] font-medium text-ink">{{ u.name }}</p>
                    <p class="font-mono text-[9px] text-ink3">{{ u.id }} · {{ u.joined }} 加入</p>
                  </div>
                </div>
              </td>
              <td class="table-cell text-[11.5px]">
                {{ u.college }}
                <span class="ml-1 font-mono text-[9.5px] text-ink3">{{ u.grade }}</span>
              </td>
              <td class="table-cell">
                <span
                  class="font-mono text-[12px]"
                  :class="u.credit >= 90 ? 'text-teal' : u.credit >= 80 ? 'text-ink2' : 'text-azure'"
                >
                  {{ u.credit }}
                </span>
              </td>
              <td class="table-cell font-mono text-[11.5px]">{{ u.sold }}</td>
              <td class="table-cell">
                <span
                  class="inline-block whitespace-nowrap rounded-full px-2 py-0.5 font-mono text-[9.5px]"
                  :class="u.verified ? 'bg-teal/10 text-teal' : 'bg-cyan/15 text-[#0A6E8A]'"
                >
                  {{ u.verified ? '已实名' : '待审核' }}
                </span>
              </td>
              <td class="table-cell">
                <span
                  class="inline-block whitespace-nowrap rounded-full px-2 py-0.5 font-mono text-[9.5px]"
                  :class="u.banned ? 'bg-azure/10 text-azure' : 'bg-ink/[0.06] text-ink3'"
                >
                  {{ u.banned ? '已封禁' : '正常' }}
                </span>
              </td>
              <td class="table-cell">
                <div class="flex justify-end gap-1.5">
                  <button class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]" @click="openDetail(u)">
                    <Eye :size="10" /> 详情
                  </button>
                  <button
                    v-if="!u.verified"
                    class="btn btn-teal btn-sm !px-2 !py-1 !text-[10px]"
                    @click="approve(u.id)"
                  >
                    <UserCheck :size="10" /> 通过
                  </button>
                  <button
                    class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]"
                    :class="u.banned ? '' : '!text-azure'"
                    @click="toggleBan(u.id)"
                  >
                    <Ban :size="10" /> {{ u.banned ? '解封' : '封禁' }}
                  </button>
                </div>
              </td>
            </tr>
            <tr v-if="!list.length">
              <td colspan="7" class="px-4 py-12 text-center text-[12px] text-ink3">没有匹配的用户</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- 用户详情：基础资料 + 画像 Agent 结果 -->
    <AppModal
      :open="detailOpen"
      :title="detailUser ? `${detailUser.name} · 用户详情` : '用户详情'"
      width="sm:max-w-xl"
      @close="detailOpen = false"
    >
      <div v-if="detailUser" class="space-y-4">
        <div class="flex items-center gap-3 rounded-2xl border border-ink/10 bg-white/60 p-3">
          <Avatar :user="detailUser" size="md" />
          <div class="min-w-0 flex-1">
            <p class="font-serif text-[15px] font-semibold">
              {{ detailUser.name }}
              <span class="ml-1 font-mono text-[10px] font-normal text-ink3">{{ detailUser.id }}</span>
            </p>
            <p class="mt-0.5 font-mono text-[10px] text-ink3">
              {{ detailUser.college }} · {{ detailUser.grade }} · 信用 {{ detailUser.credit }}
            </p>
          </div>
          <span
            class="rounded-full px-2 py-0.5 font-mono text-[9.5px]"
            :class="detailUser.banned ? 'bg-azure/10 text-azure' : 'bg-teal/10 text-teal'"
          >
            {{ detailUser.banned ? '已封禁' : '正常' }}
          </span>
        </div>

        <div
          v-if="profileLoading"
          class="flex items-center gap-2 rounded-xl border border-dashed border-ink/15 p-4 font-mono text-[11px] text-ink3"
        >
          <Loader2 :size="12" class="animate-spin" /> 正在读取画像…
        </div>
        <template v-else-if="profile">
          <div>
            <p class="label">画像标签</p>
            <div class="mt-2 flex flex-wrap gap-1.5">
              <span
                v-for="t in profile.tags"
                :key="t"
                class="rounded-full bg-ink px-2.5 py-0.5 text-[11px] text-haze"
              >
                {{ t }}
              </span>
              <span v-if="!profile.tags?.length" class="text-[11.5px] text-ink3">暂无标签</span>
            </div>
          </div>

          <div>
            <p class="label">兴趣偏好</p>
            <ul v-if="profile.interests?.length" class="mt-2 space-y-2">
              <li
                v-for="i in profile.interests"
                :key="i.name"
                class="rounded-xl border border-ink/10 bg-white/60 px-3 py-2"
              >
                <div class="flex items-center gap-2">
                  <span class="text-[12px] font-medium text-ink">{{ i.name }}</span>
                  <span class="ml-auto font-mono text-[10px] text-ink3">{{ Math.round((i.weight ?? 0) * 100) }}%</span>
                </div>
                <div class="mt-1.5 h-1 overflow-hidden rounded-full bg-ink/10">
                  <div
                    class="h-full rounded-full bg-azure"
                    :style="{ width: `${Math.round((i.weight ?? 0) * 100)}%` }"
                  />
                </div>
                <p v-if="i.evidence" class="mt-1.5 text-[10.5px] leading-relaxed text-ink3">依据：{{ i.evidence }}</p>
              </li>
            </ul>
            <p v-else class="mt-2 text-[11.5px] text-ink3">暂无兴趣数据</p>
          </div>

          <div>
            <p class="label">推理摘要</p>
            <p class="mt-2 rounded-xl border border-ink/10 bg-azure/[0.04] px-3 py-2.5 text-[12px] leading-relaxed text-ink2">
              {{ profile.summary || '暂无摘要' }}
            </p>
          </div>

          <div class="flex items-center justify-between rounded-xl border border-dashed border-ink/15 px-3 py-2 font-mono text-[10px] text-ink3">
            <span>最近活跃时间</span>
            <span class="text-ink2">{{ formatTime(profile.lastActiveAt) }}</span>
          </div>
        </template>
        <p v-else class="text-[11.5px] text-ink3">暂无画像数据</p>
      </div>
    </AppModal>
  </div>
</template>
