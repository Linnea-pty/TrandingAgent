<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ImagePlus, Loader2, Megaphone, Plus, Save, Trash2, Upload, X } from 'lucide-vue-next'
import type { Banner } from '@/types'
import { compressImage } from '@/api/image'

import { useMarketStore } from '@/stores/market'
const market = useMarketStore()
const {
  addBanner,
  addNotice,
  removeBanner,
  removeNotice,
  saveBanner,
  saveContentSettings,
  state,
  toast,
  toggleBanner,
  uploadImage,
} = market

const toneMap: Record<string, string> = {
  teal: 'bg-teal',
  azure: 'bg-azure',
  cyan: 'bg-cyan',
}
const online = computed(() => state.banners.filter((b) => b.on).length)
const draftNotice = ref('')

/** 轮换速度草稿：拖动时预览实时变化，点击保存后写入后端 */
const bannerDraft = ref(state.contentSettings.bannerInterval)
const noticeDraft = ref(state.contentSettings.noticeInterval)
const savingSettings = ref(false)

/* ---------------------------------------------------------------- 轮播图管理 */

const imageInput = ref<HTMLInputElement>()
const uploadTargetId = ref('')
const uploadingId = ref('')

function pickImage(b: Banner) {
  uploadTargetId.value = b.id
  imageInput.value?.click()
}

async function onPickImage(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  const target = state.banners.find((b) => b.id === uploadTargetId.value)
  if (!target) return
  uploadingId.value = target.id
  try {
    const compressed = await compressImage(file, 1600, 0.85)
    const stored = await uploadImage(compressed, 'banner')
    target.imageUrl = stored.url
    await saveBanner(target)
    toast('轮播图片已上传并保存')
  } catch (error) {
    toast(error instanceof Error ? error.message : '图片上传失败，请稍后重试', 'warn')
  } finally {
    uploadingId.value = ''
    uploadTargetId.value = ''
  }
}

async function clearImage(b: Banner) {
  b.imageUrl = ''
  await persistBanner(b)
}

async function persistBanner(b: Banner) {
  try {
    await saveBanner(b)
  } catch (error) {
    toast(error instanceof Error ? error.message : '保存失败，请稍后重试', 'warn')
  }
}

async function switchBanner(b: Banner) {
  try {
    await toggleBanner(b)
  } catch (error) {
    toast(error instanceof Error ? error.message : '操作失败，请稍后重试', 'warn')
  }
}

async function createBanner() {
  try {
    await addBanner()
  } catch (error) {
    toast(error instanceof Error ? error.message : '新增失败，请稍后重试', 'warn')
  }
}

async function dropBanner(id: string) {
  try {
    await removeBanner(id)
  } catch (error) {
    toast(error instanceof Error ? error.message : '删除失败，请稍后重试', 'warn')
  }
}

/* ---------------------------------------------------------------- 公告管理 */

async function publishNotice() {
  const text = draftNotice.value.trim()
  if (!text) return toast('请输入公告内容', 'warn')
  try {
    await addNotice(text)
    draftNotice.value = ''
  } catch (error) {
    toast(error instanceof Error ? error.message : '发布失败，请稍后重试', 'warn')
  }
}

async function dropNotice(id: string) {
  try {
    await removeNotice(id)
  } catch (error) {
    toast(error instanceof Error ? error.message : '撤下失败，请稍后重试', 'warn')
  }
}

/* ---------------------------------------------------------------- 轮换速度设置 */

const dirtySettings = computed(
  () =>
    bannerDraft.value !== state.contentSettings.bannerInterval ||
    noticeDraft.value !== state.contentSettings.noticeInterval,
)

async function persistSettings() {
  savingSettings.value = true
  try {
    await saveContentSettings({
      bannerInterval: Math.max(2, Math.min(15, bannerDraft.value)),
      noticeInterval: Math.max(5, Math.min(60, noticeDraft.value)),
    })
  } catch (error) {
    toast(error instanceof Error ? error.message : '保存失败，请稍后重试', 'warn')
  } finally {
    savingSettings.value = false
  }
}

/* ---------------------------------------------------------------- 小演示预览 */

const previewBanners = computed(() => state.banners.filter((b) => b.on))
const previewIndex = ref(0)
const previewIndexSafe = computed(() =>
  previewBanners.value.length ? Math.min(previewIndex.value, previewBanners.value.length - 1) : 0,
)
let previewTimer: number | undefined

function stopPreview() {
  if (previewTimer !== undefined) window.clearInterval(previewTimer)
  previewTimer = undefined
}

function startPreview() {
  stopPreview()
  if (previewBanners.value.length < 2) {
    previewIndex.value = 0
    return
  }
  previewTimer = window.setInterval(() => {
    previewIndex.value = (previewIndexSafe.value + 1) % previewBanners.value.length
  }, Math.max(2, bannerDraft.value) * 1000)
}

function previewGoTo(index: number) {
  previewIndex.value = index
  startPreview()
}

const previewNoticeList = computed(() => [...state.notices, ...state.notices])
const previewNoticeDuration = computed(() => Math.max(5, noticeDraft.value))

onMounted(startPreview)
onBeforeUnmount(stopPreview)
watch([() => previewBanners.value.length, bannerDraft], startPreview)
</script>

<template>
  <div class="space-y-4">
    <input
      ref="imageInput"
      type="file"
      accept="image/jpeg,image/png,image/webp"
      class="hidden"
      @change="onPickImage"
    />

    <!-- 轮播 -->
    <section class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-5">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 class="flex items-center gap-1.5 font-serif text-[15px] font-semibold"><ImagePlus :size="15" class="text-ink3" /> 首页轮播</h2>
          <p class="mt-1 font-mono text-[9px] uppercase tracking-widest text-ink3">{{ online }} / {{ state.banners.length }} 张在线 · 支持上传背景图</p>
        </div>
        <button class="btn btn-primary btn-sm" @click="createBanner"><Plus :size="13" /> 新增轮播</button>
      </div>

      <div class="mt-4 space-y-2.5">
        <article
          v-for="b in state.banners"
          :key="b.id"
          class="rounded-xl border border-ink/10 bg-haze/60 p-3.5"
        >
          <div class="flex flex-wrap items-center gap-3">
            <!-- 缩略图 / 图片上传 -->
            <div class="relative h-14 w-24 shrink-0 overflow-hidden rounded-lg" :class="toneMap[b.tone] ?? 'bg-ink'">
              <img v-if="b.imageUrl" :src="b.imageUrl" :alt="b.title" class="h-full w-full object-cover" />
              <span v-else class="grid h-full w-full place-items-center font-mono text-[8px] uppercase tracking-widest text-haze/80">
                无图片
              </span>
            </div>
            <div class="flex shrink-0 flex-col gap-1">
              <button
                class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]"
                :disabled="uploadingId === b.id"
                @click="pickImage(b)"
              >
                <Loader2 v-if="uploadingId === b.id" :size="10" class="animate-spin" />
                <Upload v-else :size="10" />
                {{ b.imageUrl ? '更换图片' : '上传图片' }}
              </button>
              <button
                v-if="b.imageUrl"
                class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px] !text-azure"
                @click="clearImage(b)"
              >
                <X :size="10" /> 清除图片
              </button>
            </div>

            <div class="min-w-0 flex-1">
              <input
                v-model="b.title"
                class="w-full rounded-lg border border-transparent bg-transparent px-1.5 py-1 text-[13px] font-medium outline-none transition hover:border-ink/10 focus:border-ink/30 focus:bg-white"
              />
              <input
                v-model="b.sub"
                class="mt-0.5 w-full rounded-lg border border-transparent bg-transparent px-1.5 py-1 text-[11px] text-ink3 outline-none transition hover:border-ink/10 focus:border-ink/30 focus:bg-white"
              />
            </div>

            <button
              class="relative h-6 w-11 shrink-0 rounded-full transition"
              :class="b.on ? 'bg-teal' : 'bg-ink/20'"
              role="switch"
              :aria-checked="b.on"
              @click="switchBanner(b)"
            >
              <span
                class="absolute top-0.5 h-5 w-5 rounded-full bg-haze shadow transition-all"
                :class="b.on ? 'left-[22px]' : 'left-0.5'"
              />
            </button>

            <div class="flex gap-1">
              <button class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px]" @click="persistBanner(b)">
                <Save :size="10" /> 保存
              </button>
              <button class="btn btn-ghost btn-sm !px-2 !py-1 !text-[10px] !text-azure" @click="dropBanner(b.id)">
                <Trash2 :size="10" />
              </button>
            </div>
          </div>
        </article>
      </div>
      <p class="mt-3 font-mono text-[9px] text-ink3">
        建议尺寸 1600×400 的横图（JPG / PNG / WebP，上传后自动压缩），未上传图片时使用主题色渐变背景。
      </p>
    </section>

    <div class="grid gap-4 lg:grid-cols-2">
      <!-- 公告 -->
      <section class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-5">
        <h2 class="flex items-center gap-1.5 font-serif text-[15px] font-semibold"><Megaphone :size="15" class="text-ink3" /> 校园公告</h2>
        <p class="mt-1 font-mono text-[9px] uppercase tracking-widest text-ink3">显示在顶部跑马灯</p>

        <div class="mt-3 flex gap-2">
          <input
            v-model="draftNotice"
            class="field !py-2 !text-[12px]"
            placeholder="输入新公告，例如「本周六面交点调整」"
            @keydown.enter="publishNotice"
          />
          <button class="btn btn-primary btn-sm shrink-0" @click="publishNotice"><Plus :size="13" /></button>
        </div>

        <ul class="mt-3 space-y-2">
          <li v-for="n in state.notices" :key="n.id" class="flex items-start gap-2 rounded-xl border border-ink/10 bg-haze/60 p-2.5">
            <span class="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-azure" />
            <div class="min-w-0 flex-1">
              <p class="text-[11.5px] leading-relaxed text-ink2">{{ n.text }}</p>
              <p class="mt-0.5 font-mono text-[9px] text-ink3">{{ n.time }}</p>
            </div>
            <button class="text-ink3 transition hover:text-azure" aria-label="删除公告" @click="dropNotice(n.id)">
              <Trash2 :size="12" />
            </button>
          </li>
          <li v-if="!state.notices.length" class="rounded-xl border border-dashed border-ink/20 py-6 text-center text-[11px] text-ink3">
            暂无公告，发布后会出现在顶部跑马灯
          </li>
        </ul>
      </section>

      <!-- 轮换速度设置 -->
      <section class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-5">
        <div class="flex items-center justify-between gap-2">
          <div>
            <h2 class="font-serif text-[15px] font-semibold">轮换速度</h2>
            <p class="mt-1 font-mono text-[9px] uppercase tracking-widest text-ink3">轮播图 · 公告跑马灯</p>
          </div>
          <button
            class="btn btn-sm"
            :class="dirtySettings ? 'btn-primary' : 'btn-ghost'"
            :disabled="savingSettings"
            @click="persistSettings"
          >
            <Loader2 v-if="savingSettings" :size="13" class="animate-spin" />
            <Save v-else :size="13" /> 保存设置
          </button>
        </div>

        <div class="mt-4 space-y-5">
          <div>
            <div class="flex items-center justify-between">
              <label class="text-[12px] font-medium text-ink2" for="banner-speed">轮播图切换间隔</label>
              <span class="font-mono text-[11px] text-azure">{{ bannerDraft }} 秒 / 张</span>
            </div>
            <input
              id="banner-speed"
              v-model.number="bannerDraft"
              type="range"
              min="2"
              max="15"
              step="1"
              class="mt-2 w-full accent-azure"
            />
            <div class="mt-1 flex justify-between font-mono text-[9px] text-ink3">
              <span>2 秒（更快）</span>
              <span>15 秒（更慢）</span>
            </div>
          </div>

          <div>
            <div class="flex items-center justify-between">
              <label class="text-[12px] font-medium text-ink2" for="notice-speed">公告跑马灯滚动一轮时长</label>
              <span class="font-mono text-[11px] text-azure">{{ noticeDraft }} 秒 / 轮</span>
            </div>
            <input
              id="notice-speed"
              v-model.number="noticeDraft"
              type="range"
              min="5"
              max="60"
              step="1"
              class="mt-2 w-full accent-azure"
            />
            <div class="mt-1 flex justify-between font-mono text-[9px] text-ink3">
              <span>5 秒（滚动更快）</span>
              <span>60 秒（滚动更慢）</span>
            </div>
          </div>
        </div>

        <p class="mt-4 font-mono text-[9px] leading-relaxed text-ink3">
          拖动滑块时下方预览会立即按新速度演示；点击「保存设置」后同步到首页轮播与顶栏公告跑马灯。
        </p>
      </section>
    </div>

    <!-- 小演示预览 -->
    <section class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-5">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 class="font-serif text-[15px] font-semibold">效果预览 · 小演示</h2>
          <p class="mt-1 font-mono text-[9px] uppercase tracking-widest text-ink3">
            仅展示已上线轮播与当前公告，按「{{ bannerDraft }}s / {{ noticeDraft }}s」演示
          </p>
        </div>
        <span v-if="dirtySettings" class="rounded-full border border-cyan/30 bg-cyan/[0.08] px-2.5 py-0.5 font-mono text-[9px] text-cyan">
          预览为未保存速度
        </span>
      </div>

      <!-- 轮播小演示 -->
      <div class="mt-4">
        <p class="mono-label !text-[9px]">首页轮播预览</p>
        <div v-if="previewBanners.length" class="mt-2">
          <div class="overflow-hidden rounded-xl border border-ink/10">
            <div
              class="flex transition-transform duration-500 ease-out"
              :style="{ transform: `translateX(-${previewIndexSafe * 100}%)` }"
            >
              <article
                v-for="(b, i) in previewBanners"
                :key="`preview-${b.id}`"
                class="relative min-h-[124px] w-full shrink-0 overflow-hidden"
                :class="b.imageUrl ? 'bg-ink text-haze' : (toneMap[b.tone] ?? 'bg-ink text-haze')"
                :aria-hidden="i !== previewIndexSafe"
              >
                <img
                  v-if="b.imageUrl"
                  :src="b.imageUrl"
                  :alt="b.title"
                  class="absolute inset-0 h-full w-full object-cover"
                />
                <div
                  v-if="b.imageUrl"
                  class="absolute inset-0 bg-gradient-to-r from-ink/80 via-ink/45 to-ink/10"
                  aria-hidden="true"
                />
                <div class="relative px-5 py-4 text-haze">
                  <p class="font-mono text-[9px] uppercase tracking-[0.22em] opacity-80">
                    Banner {{ String(i + 1).padStart(2, '0') }} / {{ String(previewBanners.length).padStart(2, '0') }}
                  </p>
                  <h3 class="mt-1.5 font-serif text-[17px] font-semibold leading-snug">{{ b.title }}</h3>
                  <p class="mt-1 line-clamp-1 text-[11px] opacity-85">{{ b.sub }}</p>
                </div>
              </article>
            </div>
          </div>
          <div class="mt-2 flex items-center gap-1.5">
            <button
              v-for="(b, i) in previewBanners"
              :key="`pdot-${b.id}`"
              class="grid h-5 w-5 place-items-center"
              :aria-label="`预览第 ${i + 1} 张轮播`"
              @click="previewGoTo(i)"
            >
              <span
                class="h-[3px] rounded-full transition-all"
                :class="i === previewIndexSafe ? 'w-5 bg-ink' : 'w-2.5 bg-ink/25 hover:bg-ink/45'"
              />
            </button>
            <span class="ml-auto font-mono text-[9px] text-ink3">
              {{ previewBanners.length > 1 ? `每 ${bannerDraft} 秒自动切换` : '仅 1 张在线，上线更多轮播后自动轮换' }}
            </span>
          </div>
        </div>
        <p v-else class="mt-2 rounded-xl border border-dashed border-ink/20 py-8 text-center text-[11.5px] text-ink3">
          当前没有在线轮播，首页将使用默认视觉
        </p>
      </div>

      <!-- 公告跑马灯小演示 -->
      <div class="mt-5">
        <p class="mono-label !text-[9px]">顶栏公告跑马灯预览</p>
        <div v-if="state.notices.length" class="mt-2 overflow-hidden rounded-full bg-ink text-haze">
          <div
            class="ticker-mask relative flex overflow-hidden py-1.5"
          >
            <div
              class="flex w-max animate-marquee gap-8 whitespace-nowrap px-3 text-[11px] text-haze/85"
              :style="{ animationDuration: `${previewNoticeDuration}s` }"
            >
              <span v-for="(n, i) in previewNoticeList" :key="`preview-notice-${n.id}-${i}`">
                {{ n.text }}
              </span>
            </div>
          </div>
        </div>
        <p v-else class="mt-2 rounded-full border border-dashed border-ink/20 py-3 text-center text-[11px] text-ink3">
          暂无公告，发布后在此演示顶部跑马灯效果
        </p>
        <p class="mt-2 font-mono text-[9px] text-ink3">
          提示：线上修改会立即写入后端数据库，刷新后保留。
        </p>
      </div>
    </section>
  </div>
</template>
