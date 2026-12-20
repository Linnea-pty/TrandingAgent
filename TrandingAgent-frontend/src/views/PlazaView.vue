<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import {
  Film,
  Heart,
  ImagePlus,
  Loader2,
  MessageSquare,
  PenLine,
  Plus,
  Send,
  ShieldCheck,
  Sparkles,
  Trash2,
  TriangleAlert,
  X,
} from 'lucide-vue-next'
import Avatar from '@/components/Avatar.vue'
import EmptyState from '@/components/EmptyState.vue'
import { api, type PublishCheckResult } from '@/api'
import { compressImage } from '@/api/image'
import type { PostComment, PostMedia } from '@/types'
import { timeAgo, useMarketStore } from '@/stores/market'
import { verdictMeta } from '@/stores/agent'
const market = useMarketStore()
const { addPost, state, toast, toggleLike, userById } = market

const topics = ['全部', '交易心得', '防骗指南', '闲置吐槽', '互助问答']
const topic = ref('全部')
const composing = ref(false)
const liked = ref<string[]>([])
const form = ref({ title: '', body: '', topic: '交易心得' })
const media = ref<PostMedia[]>([])
const uploading = ref(0)
const checking = ref(false)
const checkResult = ref<PublishCheckResult | null>(null)
const imageInput = ref<HTMLInputElement>()
const videoInput = ref<HTMLInputElement>()

const MAX_IMAGES = 9
const MAX_VIDEO_MB = 50

const imageCount = computed(() => media.value.filter((m) => m.type === 'image').length)
const hasVideo = computed(() => media.value.some((m) => m.type === 'video'))
const blockFinding = computed(() => checkResult.value?.findings.find((f) => f.verdict === 'block'))
const busy = computed(() => uploading.value > 0)

const list = computed(() =>
  topic.value === '全部' ? state.posts : state.posts.filter((p) => p.topic === topic.value),
)

const hot = computed(() => [...state.posts].sort((a, b) => b.likes - a.likes).slice(0, 4))

let checkTimer: number | undefined
watch(
  () => [form.value.title, form.value.body, form.value.topic, media.value.map((m) => m.url).join(',')],
  () => {
    window.clearTimeout(checkTimer)
    if (!form.value.title.trim() && !form.value.body.trim() && !media.value.length) {
      checkResult.value = null
      return
    }
    checkTimer = window.setTimeout(runCheck, 450)
  },
)

onBeforeUnmount(() => window.clearTimeout(checkTimer))

async function runCheck() {
  checking.value = true
  try {
    checkResult.value = await api.postCheck({
      title: form.value.title,
      body: form.value.body,
      topic: form.value.topic,
      media: media.value,
    })
  } catch {
    /* 预检失败不阻断编辑，发布时服务端仍会再次审核 */
  } finally {
    checking.value = false
  }
}

async function onPickImages(event: Event) {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  for (const file of files) {
    if (imageCount.value >= MAX_IMAGES) {
      toast(`最多上传 ${MAX_IMAGES} 张图片`, 'warn')
      break
    }
    uploading.value += 1
    try {
      const compressed = await compressImage(file, 1600, 0.85)
      const stored = await api.uploadImage(compressed, 'post')
      media.value.push({
        type: 'image',
        url: stored.url,
        thumbUrl: stored.thumbUrl,
        width: stored.width,
        height: stored.height,
      })
    } catch (error) {
      toast(error instanceof Error ? error.message : '图片上传失败', 'warn')
    } finally {
      uploading.value -= 1
    }
  }
}

function probeVideoDuration(file: File): Promise<number> {
  return new Promise((resolve) => {
    const url = URL.createObjectURL(file)
    const video = document.createElement('video')
    let settled = false
    const finish = (value: number) => {
      if (settled) return
      settled = true
      URL.revokeObjectURL(url)
      resolve(value)
    }
    video.preload = 'metadata'
    video.onloadedmetadata = () => finish(Number.isFinite(video.duration) ? Math.round(video.duration) : 0)
    video.onerror = () => finish(0)
    video.src = url
    window.setTimeout(() => finish(0), 3000)
  })
}

async function onPickVideo(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (hasVideo.value) {
    toast('每条分享最多上传 1 个视频', 'warn')
    return
  }
  if (file.size > MAX_VIDEO_MB * 1024 * 1024) {
    toast(`视频不能超过 ${MAX_VIDEO_MB}MB`, 'warn')
    return
  }
  uploading.value += 1
  try {
    const duration = await probeVideoDuration(file)
    const stored = await api.uploadVideo(file, 'post')
    media.value.push({ type: 'video', url: stored.url, duration })
  } catch (error) {
    toast(error instanceof Error ? error.message : '视频上传失败', 'warn')
  } finally {
    uploading.value -= 1
  }
}

function removeMedia(index: number) {
  media.value.splice(index, 1)
}

function resetEditor() {
  form.value = { title: '', body: '', topic: '交易心得' }
  media.value = []
  checkResult.value = null
  window.clearTimeout(checkTimer)
}

async function like(id: string) {
  if (liked.value.includes(id)) {
    toast('你已经点过赞了', 'warn')
    return
  }
  try {
    await toggleLike(id)
    liked.value = [...liked.value, id]
  } catch (error) {
    toast(error instanceof Error ? error.message : '点赞失败，请稍后重试', 'warn')
  }
}

/* ---------------------------------------------------------------- 评论 */
const comments = ref<Record<string, PostComment[]>>({})
const commentsOpen = ref<Record<string, boolean>>({})
const commentDrafts = ref<Record<string, string>>({})
const commentLoading = ref<Record<string, boolean>>({})
const commentPosting = ref<Record<string, boolean>>({})

function canDeleteComment(comment: PostComment) {
  return comment.userId === state.userId || market.isAdmin
}

async function loadComments(postId: string) {
  commentLoading.value = { ...commentLoading.value, [postId]: true }
  try {
    const list = await api.postComments(postId)
    comments.value = { ...comments.value, [postId]: list }
  } catch (error) {
    toast(error instanceof Error ? error.message : '评论加载失败', 'warn')
  } finally {
    commentLoading.value = { ...commentLoading.value, [postId]: false }
  }
}

async function toggleComments(postId: string) {
  const open = !commentsOpen.value[postId]
  commentsOpen.value = { ...commentsOpen.value, [postId]: open }
  if (open && !comments.value[postId]) await loadComments(postId)
}

async function submitComment(postId: string) {
  const text = (commentDrafts.value[postId] || '').trim()
  if (!text || commentPosting.value[postId]) return
  commentPosting.value = { ...commentPosting.value, [postId]: true }
  try {
    const created = await api.addComment(postId, text)
    comments.value = { ...comments.value, [postId]: [...(comments.value[postId] || []), created] }
    commentDrafts.value = { ...commentDrafts.value, [postId]: '' }
    const post = state.posts.find((p) => p.id === postId)
    if (post) post.comments += 1
  } catch (error) {
    toast(error instanceof Error ? error.message : '评论发送失败', 'warn')
  } finally {
    commentPosting.value = { ...commentPosting.value, [postId]: false }
  }
}

async function removeComment(postId: string, comment: PostComment) {
  try {
    await api.deleteComment(postId, comment.id)
    comments.value = {
      ...comments.value,
      [postId]: (comments.value[postId] || []).filter((c) => c.id !== comment.id),
    }
    const post = state.posts.find((p) => p.id === postId)
    if (post) post.comments = Math.max(0, post.comments - 1)
  } catch (error) {
    toast(error instanceof Error ? error.message : '删除评论失败', 'warn')
  }
}

async function publish() {
  if (!form.value.title.trim()) return toast('给这条分享起个标题', 'warn')
  if (!form.value.body.trim()) return toast('内容还空着', 'warn')
  if (busy.value) return toast('媒体文件还在上传中，请稍候', 'warn')
  if (blockFinding.value) return toast(blockFinding.value.message, 'warn')
  try {
    await addPost({
      title: form.value.title.trim(),
      body: form.value.body.trim(),
      topic: form.value.topic,
      media: media.value,
    })
    resetEditor()
    composing.value = false
  } catch (error) {
    toast(error instanceof Error ? error.message : '发布失败，请稍后重试', 'warn')
  }
}
</script>

<template>
  <div class="wrap py-8">
    <div class="flex flex-wrap items-end justify-between gap-4">
      <div>
        <p class="font-mono text-[10px] uppercase tracking-[0.26em] text-azure">Campus square</p>
        <h1 class="mt-2 display text-[34px] font-semibold md:text-[42px]">广场</h1>
        <p class="mt-2 max-w-xl text-[13px] leading-relaxed text-ink2/80">
          交易心得、防骗经验、闲置吐槽。支持图文与短视频分享，发布前由审核 Agent 守门。
        </p>
      </div>
      <button class="btn btn-primary btn-sm" @click="composing = !composing">
        <PenLine v-if="!composing" :size="14" />
        <X v-else :size="14" />
        {{ composing ? '收起编辑器' : '写点什么' }}
      </button>
    </div>

    <div class="mt-6 grid gap-7 lg:grid-cols-[1fr_300px]">
      <div>
        <!-- 编辑器 -->
        <Transition
          enter-active-class="transition duration-300"
          enter-from-class="opacity-0 -translate-y-2"
          leave-active-class="transition duration-200"
          leave-to-class="opacity-0"
        >
          <section v-if="composing" class="panel mb-5 p-5">
            <div class="flex flex-wrap items-center gap-2">
              <select v-model="form.topic" class="field !w-auto !py-2 !text-[12px]">
                <option v-for="t in topics.slice(1)" :key="t">{{ t }}</option>
              </select>
              <span class="font-mono text-[9px] uppercase tracking-widest text-ink3">话题</span>
            </div>
            <input v-model="form.title" maxlength="40" class="field mt-3" placeholder="一个具体的标题，更容易被读完" />
            <textarea
              v-model="form.body"
              rows="4"
              maxlength="500"
              class="field mt-3 resize-none"
              placeholder="发生了什么？你是怎么处理的？给其他同学什么建议？"
            />

            <!-- 媒体区 -->
            <div class="mt-3">
              <div v-if="media.length" class="grid grid-cols-2 gap-2 sm:grid-cols-3">
                <div
                  v-for="(m, i) in media"
                  :key="m.url"
                  class="group relative overflow-hidden rounded-xl border border-ink/10 bg-haze"
                >
                  <video
                    v-if="m.type === 'video'"
                    :src="m.url"
                    controls
                    preload="metadata"
                    class="h-32 w-full bg-black object-cover"
                  />
                  <img
                    v-else
                    :src="m.thumbUrl || m.url"
                    :alt="form.title || '图片预览'"
                    class="h-32 w-full object-cover"
                  />
                  <span
                    v-if="m.type === 'video'"
                    class="pointer-events-none absolute left-2 top-2 inline-flex items-center gap-1 rounded-full bg-ink/70 px-2 py-0.5 font-mono text-[9px] text-haze"
                  >
                    <Film :size="10" /> {{ m.duration ? `${m.duration}s` : '视频' }}
                  </span>
                  <button
                    type="button"
                    class="absolute right-2 top-2 grid h-6 w-6 place-items-center rounded-full bg-ink/75 text-haze transition hover:bg-ink"
                    aria-label="移除媒体"
                    @click="removeMedia(i)"
                  >
                    <Trash2 :size="11" />
                  </button>
                </div>
              </div>

              <div class="mt-2.5 flex flex-wrap items-center gap-2">
                <input
                  ref="imageInput"
                  type="file"
                  accept="image/jpeg,image/png,image/webp"
                  multiple
                  class="hidden"
                  @change="onPickImages"
                />
                <input
                  ref="videoInput"
                  type="file"
                  accept="video/mp4,video/webm,video/quicktime"
                  class="hidden"
                  @change="onPickVideo"
                />
                <button
                  type="button"
                  class="btn btn-sm btn-ghost"
                  :disabled="busy || imageCount >= MAX_IMAGES"
                  @click="imageInput?.click()"
                >
                  <ImagePlus :size="13" /> 添加图片 {{ imageCount }}/{{ MAX_IMAGES }}
                </button>
                <button
                  type="button"
                  class="btn btn-sm btn-ghost"
                  :disabled="busy || hasVideo"
                  @click="videoInput?.click()"
                >
                  <Film :size="13" /> {{ hasVideo ? '已添加视频' : '添加视频' }}
                </button>
                <span v-if="uploading > 0" class="inline-flex items-center gap-1.5 font-mono text-[10px] text-azure">
                  <Loader2 :size="12" class="animate-spin" /> 正在上传 {{ uploading }} 个文件
                </span>
                <span class="font-mono text-[9px] text-ink3">
                  最多 {{ MAX_IMAGES }} 张图片 + 1 个视频（视频 ≤ {{ MAX_VIDEO_MB }}MB）
                </span>
              </div>
            </div>

            <!-- 审核 Agent 预检结果 -->
            <div
              v-if="checkResult"
              class="mt-3 rounded-xl border px-3 py-2.5"
              :class="
                checkResult.verdict === 'block'
                  ? 'border-azure/35 bg-azure/[0.05]'
                  : checkResult.verdict === 'suggest'
                    ? 'border-cyan/35 bg-cyan/[0.06]'
                    : 'border-teal/30 bg-teal/[0.05]'
              "
            >
              <div class="flex items-center gap-2">
                <ShieldCheck :size="12" class="text-ink3" />
                <span class="font-mono text-[9px] uppercase tracking-widest text-ink3">审核 Agent 预检</span>
                <span
                  class="rounded border px-1.5 py-0.5 font-mono text-[8.5px] font-semibold"
                  :class="verdictMeta[checkResult.verdict].cls"
                >
                  {{ verdictMeta[checkResult.verdict].label }}
                </span>
                <span v-if="checking" class="inline-flex items-center gap-1 font-mono text-[9px] text-ink3">
                  <Loader2 :size="10" class="animate-spin" /> 检测中
                </span>
              </div>
              <ul class="mt-2 space-y-1.5">
                <li
                  v-for="f in checkResult.findings.filter((item) => item.verdict !== 'pass')"
                  :key="f.id"
                  class="text-[11px] leading-relaxed text-ink2"
                >
                  <span class="font-mono text-[9px] text-ink3">{{ f.rule }}</span> · {{ f.message }}
                  <span v-if="f.fix" class="text-azure"> {{ f.fix }}</span>
                  <span v-if="f.evidence" class="mt-0.5 block font-mono text-[9.5px] text-ink3">
                    证据：「{{ f.evidence }}」
                  </span>
                </li>
                <li
                  v-if="checkResult.verdict === 'pass'"
                  class="text-[11px] text-ink2"
                >
                  {{ checkResult.findings[0]?.message || '未发现违规内容，可以放心发布。' }}
                </li>
              </ul>
            </div>

            <div class="mt-3 flex items-center justify-between">
              <p class="flex items-center gap-1 font-mono text-[9px] uppercase tracking-widest text-ink3">
                <ShieldCheck :size="10" /> 发布前请隐去他人隐私，违规内容会被审核 Agent 拦截
              </p>
              <button class="btn btn-primary btn-sm" :disabled="busy" @click="publish">
                <Loader2 v-if="busy" :size="13" class="animate-spin" />
                <Plus v-else :size="13" /> 发布
              </button>
            </div>
          </section>
        </Transition>

        <!-- 话题 -->
        <div class="flex flex-wrap gap-1.5">
          <button
            v-for="t in topics"
            :key="t"
            class="chip !px-3 !py-1.5 !text-[12px]"
            :class="{ 'chip-on': topic === t }"
            @click="topic = t"
          >
            {{ t }}
          </button>
        </div>

        <div v-if="!list.length" class="mt-5">
          <EmptyState title="这个话题还没有内容" desc="成为第一个开口的人。">
            <button class="btn btn-primary btn-sm" @click="composing = true">写点什么</button>
          </EmptyState>
        </div>

        <div v-else class="mt-4 space-y-3">
          <article
            v-for="p in list"
            :key="p.id"
            class="group rounded-2xl border border-ink/10 bg-[#F7FBFF] p-5 transition hover:border-ink/20 hover:shadow-tag"
          >
            <header class="flex items-center gap-2.5">
              <Avatar :user="userById(p.userId)" size="sm" show-verified />
              <div class="min-w-0">
                <p class="text-[12.5px] font-medium">{{ userById(p.userId)?.name }}</p>
                <p class="font-mono text-[9.5px] text-ink3">
                  {{ userById(p.userId)?.college }} · {{ timeAgo(p.createdAt) }}
                </p>
              </div>
              <span class="ml-auto rounded-full border border-ink/15 px-2.5 py-0.5 font-mono text-[9.5px] text-ink3">
                # {{ p.topic }}
              </span>
            </header>

            <h2 class="mt-3.5 font-serif text-[16.5px] font-semibold leading-snug transition group-hover:text-azure">
              {{ p.title }}
            </h2>
            <p class="mt-2 whitespace-pre-line text-[12.5px] leading-[1.85] text-ink2/85">{{ p.body }}</p>

            <!-- 帖子媒体 -->
            <div
              v-if="p.media?.length"
              class="mt-3 grid gap-2"
              :class="p.media.length === 1 ? 'grid-cols-1' : p.media.length === 2 ? 'grid-cols-2' : 'grid-cols-2 sm:grid-cols-3'"
            >
              <template v-for="(m, i) in p.media" :key="`${p.id}-${i}`">
                <video
                  v-if="m.type === 'video'"
                  :src="m.url"
                  controls
                  preload="metadata"
                  class="w-full rounded-xl border border-ink/10 bg-black"
                  style="max-height: 380px"
                />
                <a
                  v-else
                  :href="m.url"
                  target="_blank"
                  rel="noreferrer"
                  class="overflow-hidden rounded-xl border border-ink/10 bg-haze"
                >
                  <img
                    :src="m.thumbUrl || m.url"
                    :alt="p.title"
                    loading="lazy"
                    class="h-full max-h-[320px] w-full object-cover transition duration-300 hover:scale-[1.02]"
                  />
                </a>
              </template>
            </div>

            <!-- 监控 Agent 观察提示（只写状态，不打断浏览） -->
            <p
              v-if="(p.monitorStatus === 'watch' || p.monitorStatus === 'high') && p.monitorNote"
              class="mt-3 flex items-start gap-1.5 rounded-lg border px-2.5 py-1.5 font-mono text-[9.5px] leading-relaxed text-ink2"
              :class="
                p.monitorStatus === 'high'
                  ? 'border-azure/30 bg-azure/[0.06]'
                  : 'border-cyan/25 bg-cyan/[0.06]'
              "
            >
              <TriangleAlert
                :size="11"
                class="mt-0.5 shrink-0"
                :class="p.monitorStatus === 'high' ? 'text-azure' : 'text-cyan'"
              />
              监控 Agent 观察：{{ p.monitorNote }}
            </p>

            <footer class="mt-4 flex items-center gap-4 border-t border-dashed border-ink/15 pt-3">
              <button
                class="flex items-center gap-1.5 text-[11.5px] transition"
                :class="liked.includes(p.id) ? 'text-azure' : 'text-ink3 hover:text-azure'"
                @click="like(p.id)"
              >
                <Heart :size="13" :class="liked.includes(p.id) ? 'fill-azure' : ''" /> {{ p.likes }}
              </button>
              <button
                class="flex items-center gap-1.5 text-[11.5px] transition"
                :class="commentsOpen[p.id] ? 'text-azure' : 'text-ink3 hover:text-azure'"
                @click="toggleComments(p.id)"
              >
                <MessageSquare :size="13" /> {{ p.comments }}
              </button>
              <span
                class="flex items-center gap-1 font-mono text-[9px] uppercase tracking-widest"
                :class="
                  p.monitorStatus === 'high'
                    ? 'text-azure'
                    : p.monitorStatus === 'watch'
                      ? 'text-cyan'
                      : 'text-ink3/70'
                "
                :title="p.monitorNote || '监控 Agent 持续观察中'"
              >
                <ShieldCheck :size="10" /> 监控 ·
                {{ p.monitorStatus === 'high' ? '高风险' : p.monitorStatus === 'watch' ? '关注' : '正常' }}
              </span>
              <span class="ml-auto font-mono text-[9px] uppercase tracking-widest text-ink3/70">校园广场</span>
            </footer>

            <!-- 评论区 -->
            <div v-if="commentsOpen[p.id]" class="mt-3 rounded-xl border border-ink/10 bg-haze/40 p-3">
              <div v-if="commentLoading[p.id]" class="flex items-center gap-1.5 py-2 font-mono text-[10px] text-ink3">
                <Loader2 :size="11" class="animate-spin" /> 评论加载中
              </div>
              <template v-else>
                <p v-if="!(comments[p.id]?.length)" class="py-1 text-[11.5px] text-ink3">还没有评论，来说两句。</p>
                <ul v-else class="space-y-3">
                  <li v-for="c in comments[p.id]" :key="c.id" class="flex gap-2.5">
                    <Avatar :user="userById(c.userId)" size="xs" />
                    <div class="min-w-0 flex-1">
                      <div class="flex items-center gap-2">
                        <span class="text-[11.5px] font-medium text-ink">{{ userById(c.userId)?.name || '同学' }}</span>
                        <span class="font-mono text-[9px] text-ink3">{{ timeAgo(c.createdAt) }}</span>
                        <button
                          v-if="canDeleteComment(c)"
                          class="ml-auto text-ink3 transition hover:text-azure"
                          aria-label="删除评论"
                          @click="removeComment(p.id, c)"
                        >
                          <Trash2 :size="11" />
                        </button>
                      </div>
                      <p class="mt-0.5 whitespace-pre-line text-[12px] leading-relaxed text-ink2">{{ c.body }}</p>
                    </div>
                  </li>
                </ul>
                <form class="mt-3 flex items-center gap-2" @submit.prevent="submitComment(p.id)">
                  <input
                    v-model="commentDrafts[p.id]"
                    maxlength="300"
                    class="field !py-2 !text-[12px]"
                    placeholder="友善评论，一起交流…"
                  />
                  <button
                    type="submit"
                    class="btn btn-primary btn-sm shrink-0"
                    :disabled="commentPosting[p.id] || !(commentDrafts[p.id] || '').trim()"
                  >
                    <Loader2 v-if="commentPosting[p.id]" :size="12" class="animate-spin" />
                    <Send v-else :size="12" /> 发送
                  </button>
                </form>
              </template>
            </div>
          </article>
        </div>
      </div>

      <!-- 侧栏 -->
      <aside class="space-y-4 lg:sticky lg:top-32 lg:self-start">
        <div class="rounded-2xl border border-ink/10 bg-ink p-5 text-haze">
          <p class="font-mono text-[10px] uppercase tracking-[0.22em] text-cyan">House rules</p>
          <h2 class="mt-2 font-serif text-[16px] font-semibold">广场三条</h2>
          <ul class="mt-3 space-y-3 text-[11.5px] leading-relaxed text-haze/70">
            <li>01 · 不挂人，不泄露宿舍号与手机号。</li>
            <li>02 · 交易纠纷请走订单举报，不在广场对线。</li>
            <li>03 · 广告与拉群一律删除，不接受求情。</li>
          </ul>
        </div>

        <div class="rounded-2xl border border-ink/10 bg-[#F7FBFF] p-5">
          <p class="flex items-center gap-1.5 font-mono text-[9px] uppercase tracking-[0.2em] text-ink3">
            <Sparkles :size="10" /> 本周热帖
          </p>
          <ol class="mt-3 space-y-3">
            <li v-for="(p, i) in hot" :key="p.id" class="flex gap-2.5">
              <span class="font-mono text-[10px]" :class="i === 0 ? 'text-azure' : 'text-ink3'">0{{ i + 1 }}</span>
              <p class="line-clamp-2 text-[11.5px] leading-snug text-ink2">{{ p.title }}</p>
            </li>
          </ol>
        </div>

        <div class="rounded-2xl border border-dashed border-azure/40 bg-azure/[0.04] p-5">
          <p class="font-serif text-[13px] font-semibold text-azure">遇到诈骗？</p>
          <p class="mt-2 text-[11px] leading-relaxed text-ink2/80">
            立刻停止转账，保留聊天记录，在订单页发起举报。平台会冻结相关账号并同步学校保卫处。
          </p>
          <router-link to="/orders" class="mt-3 inline-block font-mono text-[10px] uppercase tracking-widest text-azure hover:underline">
            前往订单举报 →
          </router-link>
        </div>
      </aside>
    </div>
  </div>
</template>
