import { computed, reactive, ref } from 'vue'
import { defineStore } from 'pinia'
import type {
  Banner,
  BehaviorEventInput,
  ContentSettings,
  Conversation,
  Notice,
  Order,
  Post,
  Product,
  ProductStatus,
  Report,
  Review,
  ToastItem,
  User,
  Wanted,
} from '@/types'
import { useErrorStore } from '@/stores/error'
import { ApiError, http, setToken } from '@/api/http'
import { api, authApi, ensureSession, resetSession, type BootstrapData, type ProductInput, type StoredImage } from '@/api'

/* ------------------------------------------------------------------ 纯工具（无状态，直接导出） */

export const money = (n: number) => n.toLocaleString('zh-CN')

export function timeAgo(iso: string) {
  const diff = Date.now() - new Date(iso).getTime()
  const mins = Math.floor(diff / 60000)
  if (mins < 1) return '刚刚'
  if (mins < 60) return `${mins} 分钟前`
  const hours = Math.floor(mins / 60)
  if (hours < 24) return `${hours} 小时前`
  const days = Math.floor(hours / 24)
  if (days < 30) return `${days} 天前`
  return new Date(iso).toLocaleDateString('zh-CN', { month: '2-digit', day: '2-digit' })
}

export function orderCode(order: Order) {
  const d = new Date(order.createdAt)
  const stamp = `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`
  return `QJ${stamp}${order.id.replace(/\D/g, '').padStart(4, '0')}`
}

const EMPTY_USER: User = {
  id: '',
  name: '加载中…',
  college: '',
  grade: '',
  credit: 0,
  verified: false,
  color: '#0B63F6',
  bio: '',
  joined: '',
  sold: 0,
  rating: 0,
}

function replaceById<T extends { id: string }>(list: T[], item: T) {
  const index = list.findIndex((x) => x.id === item.id)
  if (index >= 0) list.splice(index, 1, item)
  else list.unshift(item)
}

/* ------------------------------------------------------------------ 商店 */

export const useMarketStore = defineStore('market', () => {
  const errors = useErrorStore()

  const state = reactive({
    userId: '',
    users: [] as User[],
    products: [] as Product[],
    orders: [] as Order[],
    adminOrders: [] as Order[],
    wanted: [] as Wanted[],
    posts: [] as Post[],
    conversations: [] as Conversation[],
    reviews: [] as Review[],
    reports: [] as Report[],
    banners: [] as Banner[],
    notices: [] as Notice[],
    contentSettings: { bannerInterval: 6, noticeInterval: 36 } as ContentSettings,
    favorites: [] as string[],
    stats: {} as Record<string, number>,
    recommendations: [] as Product[],
  })

  const ready = ref(false)
  const recommendationsReady = ref(false)
  const impressed = new Set<string>()
  const toasts = ref<ToastItem[]>([])
  let toastSeq = 0
  let bootstrapPromise: Promise<void> | null = null

  /* ---------------------------------------------------------------- 启动 / 会话 */

  function applyBootstrap(data: BootstrapData) {
    state.userId = data.userId
    state.users = data.users
    state.products = data.products
    state.orders = data.orders
    state.wanted = data.wanted
    state.posts = data.posts
    state.conversations = data.conversations
    state.reviews = data.reviews
    state.reports = data.reports
    state.banners = data.banners
    state.notices = data.notices
    if (data.contentSettings) state.contentSettings = data.contentSettings
    state.favorites = data.favorites
    state.stats = data.stats ?? {}
    state.recommendations = []
    recommendationsReady.value = false
    impressed.clear()
    ready.value = true
  }

  async function bootstrap(force = false) {
    if (ready.value && !force) return
    if (bootstrapPromise) return bootstrapPromise
    bootstrapPromise = (async () => {
      try {
        await ensureSession()
        applyBootstrap(await api.bootstrap())
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) {
          resetSession()
          await ensureSession()
          applyBootstrap(await api.bootstrap())
          return
        }
        errors.report(error, 'market:bootstrap')
        throw error
      }
    })()
    try {
      await bootstrapPromise
    } finally {
      bootstrapPromise = null
    }
  }

  async function login(account: string, password: string, identity: string, mode: 'login' | 'register', name?: string) {
    const data = mode === 'register'
      ? await authApi.register(account, password, name || '新同学')
      : await authApi.login(account, password, identity)
    setToken(data.token)
    await bootstrap(true)
    toast(mode === 'register' ? '注册成功，去完成实名认证吧' : '登录成功，欢迎回到谦价')
    return data.user
  }

  async function logout() {
    try {
      await authApi.logout()
    } catch {
      /* 后端不可达时也允许本地退出 */
    }
    resetSession()
    state.userId = ''
    ready.value = false
    toast('已退出登录', 'warn')
  }

  async function refreshStats() {
    try {
      state.stats = await api.adminStats()
    } catch (error) {
      errors.report(error, 'market:stats')
    }
  }

  /** 运营后台需要看到全平台订单（普通页面只看当前用户订单） */
  async function loadAdminOrders() {
    try {
      state.adminOrders = await http.get<Order[]>('/admin/orders')
    } catch (error) {
      errors.report(error, 'market:adminOrders')
    }
  }

  /* ---------------------------------------------------------------- 派生数据 */

  const me = computed<User>(() => state.users.find((u) => u.id === state.userId) ?? EMPTY_USER)

  /** 运营/审核员账号：由后端用户角色字段区分，后台入口仅对该角色展示 */
  const isAdmin = computed(() => me.value.role === 'admin')

  const onSale = computed(() => state.products.filter((p) => p.status === 'on'))

  const myProducts = computed(() => state.products.filter((p) => p.sellerId === state.userId))

  const myWanted = computed(() => state.wanted.filter((w) => w.userId === state.userId))

  const myOrders = computed(() =>
    state.orders.filter((o) => o.buyerId === state.userId || o.sellerId === state.userId),
  )

  const favoriteProducts = computed(() =>
    state.favorites.map((id) => state.products.find((p) => p.id === id)).filter((p): p is Product => Boolean(p)),
  )

  const totalUnread = computed(() => state.conversations.reduce((sum, c) => sum + c.unread, 0))

  const platformStats = computed(() => ({
    users: state.stats.users ?? state.users.length,
    products: state.stats.products ?? onSale.value.length,
    orders: state.stats.orders ?? state.orders.length,
    gmv: state.stats.gmv ?? 0,
  }))

  /* ---------------------------------------------------------------- 查询 */

  const userById = (id: string) => state.users.find((u) => u.id === id)
  const productById = (id: string) => state.products.find((p) => p.id === id)
  const orderById = (id: string) => state.orders.find((o) => o.id === id)
  const isFavorite = (id: string) => state.favorites.includes(id)

  /* ---------------------------------------------------------------- 提示 */

  function toast(text: string, tone: 'ok' | 'warn' = 'ok') {
    const id = ++toastSeq
    toasts.value.push({ id, text, tone })
    window.setTimeout(() => {
      toasts.value = toasts.value.filter((t) => t.id !== id)
    }, 2600)
  }

  /* ---------------------------------------------------------------- 商品 */

  async function toggleFavorite(id: string) {
    const result = await api.toggleFavorite(id)
    if (result.favorited) {
      state.favorites = [id, ...state.favorites.filter((f) => f !== id)]
      toast('已收藏，降价时会通知你')
    } else {
      state.favorites = state.favorites.filter((f) => f !== id)
      toast('已取消收藏')
    }
  }

  async function addProduct(input: ProductInput) {
    const product = await api.createProduct(input)
    state.products = [product, ...state.products]
    await refreshStats()
    return product
  }

  async function updateProduct(id: string, patch: ProductInput) {
    const product = await api.updateProduct(id, patch)
    replaceById(state.products, product)
    return product
  }

  async function setProductStatus(id: string, status: ProductStatus) {
    const product = await api.setProductStatus(id, status)
    replaceById(state.products, product)
    if (status === 'sold') await refreshStats()
    return product
  }

  async function deleteProduct(id: string) {
    await api.deleteProduct(id)
    state.products = state.products.filter((p) => p.id !== id)
    state.favorites = state.favorites.filter((f) => f !== id)
  }

  async function deleteProductAdmin(id: string) {
    await api.adminDeleteProduct(id)
    state.products = state.products.filter((p) => p.id !== id)
    await refreshStats()
  }

  async function clearFavorites() {
    await api.clearFavorites()
    state.favorites = []
    toast('已清空收藏', 'warn')
  }

  /* ---------------------------------------------------------------- 订单 */

  async function buyProduct(product: Product, method: '校内面交' | '自提', location: string, note: string) {
    const order = await api.createOrder({ productId: product.id, method, location, note })
    state.orders = [order, ...state.orders]
    await refreshStats()
    return order
  }

  async function advanceOrder(id: string) {
    const order = await api.advanceOrder(id)
    replaceById(state.orders, order)
    if (order.status === '交易中') {
      toast('订单已确认，可以约定面交时间了')
    } else if (order.status === '已完成') {
      const product = state.products.find((p) => p.id === order.productId)
      if (product) product.status = 'sold'
      const seller = state.users.find((u) => u.id === order.sellerId)
      if (seller) seller.sold += 1
      toast('交易完成，别忘了给对方一个评价')
    }
    await refreshStats()
    return order
  }

  async function cancelOrder(id: string) {
    const order = await api.cancelOrder(id)
    replaceById(state.orders, order)
    toast('订单已取消', 'warn')
    await refreshStats()
    return order
  }

  async function adminAdvanceOrder(id: string) {
    const order = await api.adminAdvanceOrder(id)
    replaceById(state.orders, order)
    replaceById(state.adminOrders, order)
    toast('已强制推进订单状态')
    await refreshStats()
    return order
  }

  async function adminCancelOrder(id: string) {
    const order = await api.adminCancelOrder(id)
    replaceById(state.orders, order)
    replaceById(state.adminOrders, order)
    toast('订单已取消', 'warn')
    await refreshStats()
    return order
  }

  async function disputeOrder(id: string) {
    const order = await api.disputeOrder(id)
    replaceById(state.orders, order)
    replaceById(state.adminOrders, order)
    toast(`订单 ${orderCode(order)} 已标记为纠纷，等待人工介入`, 'warn')
    return order
  }

  /* ---------------------------------------------------------------- 评价 */

  async function submitReview(orderId: string, rating: number, text: string, tags: string[]) {
    const review = await api.createReview({ orderId, rating, text, tags })
    state.reviews = [review, ...state.reviews]
    const order = state.orders.find((o) => o.id === orderId)
    if (order) order.reviewed = true
    toast('评价已发布，感谢你的认真反馈')
    return review
  }

  async function deleteReview(id: string) {
    await api.deleteReview(id)
    state.reviews = state.reviews.filter((r) => r.id !== id)
    toast('该评价已删除，信用分已回滚', 'warn')
  }

  /* ---------------------------------------------------------------- 求购 */

  async function addWanted(input: { title: string; budget: number; desc: string; category: Wanted['category']; deadline?: string }) {
    const item = await api.createWanted(input)
    state.wanted = [item, ...state.wanted]
    return item
  }

  async function updateWantedStatus(id: string, status: '招募中' | '已完成') {
    const item = await api.updateWantedStatus(id, status)
    replaceById(state.wanted, item)
    toast(status === '已完成' ? '已标记为完成，恭喜收到心仪的东西' : '求购已重新开放')
    return item
  }

  async function deleteWanted(id: string) {
    await api.deleteWanted(id)
    state.wanted = state.wanted.filter((w) => w.id !== id)
    toast('已删除求购', 'warn')
  }

  /* ---------------------------------------------------------------- 广场 / 举报 */

  async function addPost(input: { title: string; body: string; topic: string; media?: Post['media'] }) {
    const post = await api.createPost(input)
    state.posts = [post, ...state.posts]
    if (post.monitorStatus === 'watch') {
      toast(`已发布，监控 Agent 标记：${post.monitorNote ?? '需持续关注'}`, 'warn')
    } else {
      toast('已发布到广场')
    }
    return post
  }

  async function toggleLike(postId: string) {
    const post = await api.likePost(postId)
    replaceById(state.posts, post)
    return post
  }

  async function submitReport(type: Report['type'], target: string, reason: string) {
    const report = await api.createReport({ type, target, reason })
    state.reports = [report, ...state.reports]
    toast('举报已提交，运营会在 24 小时内处理', 'warn')
    return report
  }

  async function resolveReport(id: string, status: Report['status']) {
    const report = await api.resolveReport(id, status)
    replaceById(state.reports, report)
    toast(status === '已处理' ? '举报已处理，违规内容已下架' : '举报已驳回', status === '已处理' ? 'ok' : 'warn')
    await refreshStats()
    return report
  }

  /* ---------------------------------------------------------------- 画像推荐 / 行为埋点 */

  async function loadRecommendations(force = false) {
    if (recommendationsReady.value && !force) return
    try {
      const feed = await api.recommendations(12)
      state.recommendations = feed.items ?? []
      recommendationsReady.value = true
    } catch (error) {
      errors.report(error, 'market:recommendations')
    }
  }

  async function dismissRecommendation(productId: string) {
    state.recommendations = state.recommendations.filter((p) => p.id !== productId)
    try {
      await api.dismissRecommendation(productId)
    } catch (error) {
      errors.report(error, 'market:dismissRecommendation')
    }
  }

  function trackEvents(events: BehaviorEventInput[]) {
    if (!events.length) return
    api.reportEvents(events).catch(() => undefined)
  }

  function trackSearch(keyword: string) {
    const text = keyword.trim()
    if (!text) return
    trackEvents([{ type: 'search', targetType: 'keyword', content: text }])
  }

  /** 推荐曝光去重上报，用于 Agent 后续评估推荐效果 */
  function trackImpressions(products: Product[]) {
    const fresh = products.filter((p) => !impressed.has(p.id))
    if (!fresh.length) return
    fresh.forEach((p) => impressed.add(p.id))
    trackEvents(fresh.map((p) => ({ type: 'rec_impression' as const, targetType: 'product', targetId: p.id })))
  }

  function trackRecClick(productId: string) {
    trackEvents([{ type: 'rec_click', targetType: 'product', targetId: productId }])
  }

  /* ---------------------------------------------------------------- 消息 */

  async function ensureConversation(peerId: string, productId?: string) {
    const conversation = await api.ensureConversation(peerId, productId)
    const existing = state.conversations.find((c) => c.id === conversation.id)
    if (existing) {
      Object.assign(existing, conversation)
    } else {
      state.conversations = [conversation, ...state.conversations]
    }
    return conversation
  }

  async function sendMessage(conversationId: string, text: string) {
    const conv = state.conversations.find((c) => c.id === conversationId)
    if (!conv || !text.trim()) return
    const result = await api.sendMessage(conversationId, text.trim())
    conv.messages.push(result.message)
    conv.time = result.message.time
  }

  async function markRead(conversationId: string) {
    const conv = state.conversations.find((c) => c.id === conversationId)
    if (!conv) return
    conv.unread = 0
    try {
      await api.readConversation(conversationId)
    } catch (error) {
      errors.report(error, 'market:markRead')
    }
  }

  /* ---------------------------------------------------------------- 用户 / 认证 */

  async function verifyMe() {
    const user = await api.verifyMe()
    replaceById(state.users, user)
    toast('实名认证已通过，信用分 +10')
    return user
  }

  async function approveUser(id: string) {
    const user = await api.approveUser(id)
    replaceById(state.users, user)
    toast(`已通过 ${user.name} 的实名认证`)
    await refreshStats()
    return user
  }

  async function banUser(id: string) {
    const user = await api.banUser(id)
    replaceById(state.users, user)
    state.products.filter((p) => p.sellerId === id).forEach((p) => (p.status = 'off'))
    toast(`已封禁 ${user.name}，其商品全部下架`, 'warn')
    await refreshStats()
    return user
  }

  async function unbanUser(id: string) {
    const user = await api.unbanUser(id)
    replaceById(state.users, user)
    toast(`已解除 ${user.name} 的封禁`)
    await refreshStats()
    return user
  }

  async function changePassword(oldPassword: string, newPassword: string) {
    await api.changePassword(oldPassword, newPassword)
    toast('密码已更新，下次登录请使用新密码')
  }

  async function updateContact(input: { phone?: string; email?: string }) {
    const user = await api.updateContact(input)
    replaceById(state.users, user)
    toast(input.phone ? '手机号已更新' : '邮箱已更新')
    return user
  }

  async function uploadImage(file: File, scene: 'product' | 'avatar' | 'post' | 'banner' = 'product'): Promise<StoredImage> {
    return api.uploadImage(file, scene)
  }

  async function updateAvatar(objectKey: string) {
    const user = await api.updateAvatar(objectKey)
    replaceById(state.users, user)
    toast('头像已更新')
    return user
  }

  /* ---------------------------------------------------------------- 内容管理 */

  async function saveBanner(banner: Banner) {
    const saved = await api.saveBanner(banner)
    replaceById(state.banners, saved)
    toast('轮播图配置已保存')
    return saved
  }

  async function toggleBanner(banner: Banner) {
    const saved = await api.toggleBanner(banner.id)
    replaceById(state.banners, saved)
    toast(saved.on ? '轮播图已上线' : '轮播图已下线', saved.on ? 'ok' : 'warn')
    return saved
  }

  async function addBanner() {
    const saved = await api.saveBanner({
      id: '',
      title: '新的校园活动',
      sub: '在这里填写活动说明',
      tone: 'teal',
      on: false,
    })
    state.banners = [...state.banners, saved]
    toast('已新增一张轮播图草稿')
    return saved
  }

  async function removeBanner(id: string) {
    await api.deleteBanner(id)
    state.banners = state.banners.filter((b) => b.id !== id)
    toast('轮播图已删除', 'warn')
  }

  async function addNotice(text: string) {
    const notice = await api.addNotice(text)
    state.notices = [notice, ...state.notices]
    toast('公告已发布，首页跑马灯会立即更新')
    return notice
  }

  async function removeNotice(id: string) {
    await api.deleteNotice(id)
    state.notices = state.notices.filter((n) => n.id !== id)
    toast('公告已撤下', 'warn')
  }

  async function saveContentSettings(input: ContentSettings) {
    const saved = await api.saveContentSettings(input)
    state.contentSettings = saved
    toast('轮换速度设置已保存')
    return saved
  }

  return {
    state,
    ready,
    toasts,
    me,
    isAdmin,
    onSale,
    myProducts,
    myWanted,
    myOrders,
    favoriteProducts,
    totalUnread,
    platformStats,
    userById,
    productById,
    orderById,
    isFavorite,
    toast,
    bootstrap,
    login,
    logout,
    refreshStats,
    loadAdminOrders,
    loadRecommendations,
    dismissRecommendation,
    trackEvents,
    trackSearch,
    trackImpressions,
    trackRecClick,
    toggleFavorite,
    addProduct,
    updateProduct,
    setProductStatus,
    deleteProduct,
    deleteProductAdmin,
    clearFavorites,
    buyProduct,
    advanceOrder,
    cancelOrder,
    adminAdvanceOrder,
    adminCancelOrder,
    disputeOrder,
    submitReview,
    deleteReview,
    addWanted,
    updateWantedStatus,
    deleteWanted,
    addPost,
    toggleLike,
    submitReport,
    resolveReport,
    ensureConversation,
    sendMessage,
    markRead,
    verifyMe,
    approveUser,
    banUser,
    unbanUser,
    changePassword,
    updateContact,
    uploadImage,
    updateAvatar,
    saveBanner,
    toggleBanner,
    addBanner,
    removeBanner,
    addNotice,
    removeNotice,
    saveContentSettings,
  }
})
