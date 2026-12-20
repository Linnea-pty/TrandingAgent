import type {
  AdminRiskContext,
  AdminUserProfile,
  AgentTask,
  Banner,
  BehaviorEventInput,
  Category,
  ContentSettings,
  Conversation,
  Condition,
  ModerationFinding,
  MonitorAlert,
  Notice,
  Order,
  Post,
  PostComment,
  Product,
  RecommendationFeed,
  Report,
  Review,
  SellerNegotiation,
  StoredVideo,
  TaskHealth,
  User,
  Wanted,
  PostMedia,
} from '@/types'
import { clearToken, getToken, http, setToken } from '@/api/http'

export interface AuthPayload {
  token: string
  user: User
}

export interface BootstrapData {
  userId: string
  me: User
  users: User[]
  products: Product[]
  orders: Order[]
  wanted: Wanted[]
  posts: Post[]
  conversations: Conversation[]
  reviews: Review[]
  reports: Report[]
  banners: Banner[]
  notices: Notice[]
  contentSettings: ContentSettings
  favorites: string[]
  favoriteProducts: Product[]
  stats: Record<string, number>
  agentSummary: Record<string, number>
  agentTasks: AgentTask[]
}

export interface PublishCheckPayload {
  title: string
  desc: string
  condition: string
  category?: string
  price?: number
  images?: unknown[]
}

export interface PublishCheckResult {
  verdict: 'pass' | 'suggest' | 'block'
  findings: ModerationFinding[]
  snapshotId: string | null
  latencyMs: number
  degraded: boolean
}

export interface ChatCheckResult {
  verdict: 'pass' | 'suggest' | 'block'
  finding: ModerationFinding | Record<string, never>
}

export interface ProductInput {
  title: string
  desc: string
  price: number
  original: number
  category: Category
  condition: Condition
  campus: string
  tags: string[]
  images?: ProductImageInput[]
}

export interface ProductImageInput {
  objectKey: string
  thumbObjectKey?: string
  width?: number
  height?: number
}

export interface StoredImage {
  url: string
  thumbUrl: string
  objectKey: string
  thumbObjectKey: string
  width: number
  height: number
}

export const authApi = {
  demo: () => http.post<AuthPayload>('/auth/demo'),
  login: (account: string, password: string, identity: string) =>
    http.post<AuthPayload>('/auth/login', { account, password, identity }),
  register: (account: string, password: string, name: string) =>
    http.post<AuthPayload>('/auth/register', { account, password, name, identity: '学号' }),
  logout: () => http.post<void>('/auth/logout'),
}

export async function ensureSession(): Promise<void> {
  if (getToken()) return
  const data = await authApi.demo()
  setToken(data.token)
}

export function resetSession() {
  clearToken()
}

export const api = {
  bootstrap: () => http.get<BootstrapData>('/bootstrap'),

  uploadImage: (file: File, scene: 'product' | 'avatar' | 'post' | 'banner' = 'product') => {
    const form = new FormData()
    form.append('file', file)
    return http.upload<StoredImage>(`/files/images?scene=${scene}`, form)
  },
  uploadVideo: (file: File, scene: 'post' | 'product' = 'post') => {
    const form = new FormData()
    form.append('file', file)
    return http.upload<StoredVideo>(`/files/videos?scene=${scene}`, form)
  },
  updateAvatar: (objectKey: string) => http.post<User>('/users/me/avatar', { objectKey }),

  /* products */
  createProduct: (input: ProductInput) => http.post<Product>('/products', input),
  updateProduct: (id: string, input: ProductInput) => http.put<Product>(`/products/${id}`, input),
  deleteProduct: (id: string) => http.del<void>(`/products/${id}`),
  adminDeleteProduct: (id: string) => http.del<void>(`/admin/products/${id}`),
  setProductStatus: (id: string, status: string) =>
    http.patch<Product>(`/products/${id}/status`, { status }),
  toggleFavorite: (productId: string) =>
    http.post<{ favorited: boolean; productId: string }>(`/favorites/${productId}/toggle`),
  clearFavorites: () => http.del<void>('/favorites'),

  /* orders */
  createOrder: (input: { productId: string; method: string; location: string; note: string }) =>
    http.post<Order>('/orders', input),
  advanceOrder: (id: string) => http.post<Order>(`/orders/${id}/advance`),
  cancelOrder: (id: string) => http.post<Order>(`/orders/${id}/cancel`),
  disputeOrder: (id: string) => http.post<Order>(`/orders/${id}/dispute`),
  adminAdvanceOrder: (id: string) => http.post<Order>(`/admin/orders/${id}/advance`),
  adminCancelOrder: (id: string) => http.post<Order>(`/admin/orders/${id}/cancel`),

  /* reviews */
  createReview: (input: { orderId: string; rating: number; text: string; tags: string[] }) =>
    http.post<Review>('/reviews', input),
  deleteReview: (id: string) => http.del<void>(`/reviews/${id}`),

  /* wanted */
  createWanted: (input: { title: string; budget: number; desc: string; category: string; deadline?: string }) =>
    http.post<Wanted>('/wanted', input),
  updateWantedStatus: (id: string, status: string) => http.patch<Wanted>(`/wanted/${id}/status`, { status }),
  deleteWanted: (id: string) => http.del<void>(`/wanted/${id}`),

  /* posts */
  createPost: (input: { title: string; body: string; topic: string; media?: PostMedia[] }) =>
    http.post<Post>('/posts', input),
  likePost: (id: string) => http.post<Post>(`/posts/${id}/like`),
  postComments: (id: string) => http.get<PostComment[]>(`/posts/${id}/comments`),
  addComment: (id: string, body: string) => http.post<PostComment>(`/posts/${id}/comments`, { body }),
  deleteComment: (postId: string, commentId: string) =>
    http.del<void>(`/posts/${postId}/comments/${commentId}`),

  /* 画像与推荐 */
  recordProductView: (id: string) => http.post<void>(`/products/${id}/view`),
  reportEvents: (events: BehaviorEventInput[]) => http.post<{ accepted: number }>('/events', events),
  recommendations: (limit = 12) => http.get<RecommendationFeed>(`/agent/recommendations?limit=${limit}`),
  dismissRecommendation: (productId: string) =>
    http.post<{ productId: string; dismissed: boolean }>('/agent/recommendations/dismiss', { productId }),

  /* conversations */
  ensureConversation: (peerId: string, productId?: string) =>
    http.post<Conversation>('/conversations/ensure', { peerId, productId }),
  sendMessage: (conversationId: string, text: string) =>
    http.post<{ message: Conversation['messages'][number]; conversationId: string }>(
      `/conversations/${conversationId}/messages`,
      { text },
    ),
  readConversation: (id: string) => http.post<Conversation>(`/conversations/${id}/read`),

  /* reports */
  createReport: (input: { type: string; target: string; reason: string }) =>
    http.post<Report>('/reports', input),
  resolveReport: (id: string, status: string) => http.patch<Report>(`/reports/${id}/status`, { status }),

  /* users */
  verifyMe: () => http.post<User>('/users/me/verify'),
  approveUser: (id: string) => http.post<User>(`/users/${id}/approve`),
  banUser: (id: string) => http.post<User>(`/users/${id}/ban`),
  unbanUser: (id: string) => http.post<User>(`/users/${id}/unban`),
  changePassword: (oldPassword: string, newPassword: string) =>
    http.post<void>('/users/me/password', { oldPassword, newPassword }),
  updateContact: (input: { phone?: string; email?: string }) => http.post<User>('/users/me/contact', input),

  /* content */
  saveBanner: (banner: Banner) => http.post<Banner>('/banners', banner),
  toggleBanner: (id: string) => http.patch<Banner>(`/banners/${id}/toggle`),
  deleteBanner: (id: string) => http.del<void>(`/banners/${id}`),
  addNotice: (text: string) => http.post<Notice>('/notices', { text }),
  deleteNotice: (id: string) => http.del<void>(`/notices/${id}`),
  saveContentSettings: (input: ContentSettings) =>
    http.put<ContentSettings>('/content/settings', input),

  /* admin */
  adminStats: () => http.get<Record<string, number>>('/admin/stats'),
  adminUserProfile: (id: string) =>
    http.get<AdminUserProfile>(`/admin/users/${encodeURIComponent(id)}/profile`),
  adminAlertDetail: (id: string) =>
    http.get<{ alert: MonitorAlert; context: AdminRiskContext }>(`/admin/monitor/alerts/${encodeURIComponent(id)}`),
  adminFindingDetail: (id: string) =>
    http.get<{ finding: ModerationFinding; context: AdminRiskContext }>(
      `/admin/moderation/findings/${encodeURIComponent(id)}`,
    ),
  adminOrderNegotiation: (id: string) =>
    http.get<{ order: Order; task: AgentTask | null }>(`/admin/orders/${encodeURIComponent(id)}/negotiation`),

  /* agent */
  createTask: (rawInput: string) => http.post<{ task: AgentTask }>('/agent/tasks', { rawInput }),
  answerTask: (taskId: string, answers: { questionId: string; answer: string }[]) =>
    http.post<{ task: AgentTask }>(`/agent/tasks/${taskId}/answers`, { answers }),
  confirmTask: (taskId: string, laneId?: string, method?: string, location?: string) =>
    http.post<{ order: Order }>(`/agent/tasks/${taskId}/confirm`, { laneId, method, location }),
  abortTask: (taskId: string) => http.post<{ task: AgentTask }>(`/agent/tasks/${taskId}/abort`),
  patchTask: (taskId: string, input: { budget?: number; deadline?: string }) =>
    http.patch<{ task: AgentTask }>(`/agent/tasks/${taskId}`, input),
  restartTask: (taskId: string, rawInput: string) =>
    http.post<{ task: AgentTask }>(`/agent/tasks/${taskId}/restart`, { rawInput }),
  decideWanted: (taskId: string, publish: boolean) =>
    http.post<{ task: AgentTask }>(`/agent/tasks/${taskId}/wanted-decision?publish=${publish}`),
  agentTasks: () => http.get<{ items: AgentTask[]; total: number }>('/agent/tasks'),
  sellerNegotiations: () =>
    http.get<{ items: SellerNegotiation[]; total: number }>('/agent/seller/negotiations'),
  agentSummary: () => http.get<Record<string, number>>('/agent/summary'),

  /* moderation */
  publishCheck: (input: PublishCheckPayload) => http.post<PublishCheckResult>('/moderation/publish-check', input),
  postCheck: (input: { title: string; body: string; topic: string; media?: PostMedia[] }) =>
    http.post<PublishCheckResult>('/moderation/post-check', input),
  chatCheck: (text: string, conversationId?: string) =>
    http.post<ChatCheckResult>('/moderation/chat-check', { text, conversationId }),
  moderationQueue: (scene = 'all', limit = 60) =>
    http.get<{ items: ModerationFinding[]; total: number }>(
      `/moderation/queue?scene=${encodeURIComponent(scene)}&limit=${limit}`,
    ),
  moderationFeedback: (id: string, feedback: 'confirmed' | 'false_positive') =>
    http.post<ModerationFinding>(`/moderation/findings/${id}/feedback`, { feedback }),

  /* monitor */
  monitorAlerts: (status = 'all', type = 'all', limit = 100) =>
    http.get<{ items: MonitorAlert[]; total: number }>(
      `/monitor/alerts?status=${encodeURIComponent(status)}&type=${encodeURIComponent(type)}&limit=${limit}`,
    ),
  monitorFeedback: (id: string, disposition: 'confirmed' | 'false_positive') =>
    http.post<MonitorAlert>(`/monitor/alerts/${id}/feedback`, { disposition }),
  taskHealth: (taskId: string) => http.get<TaskHealth>(`/monitor/tasks/${taskId}/health`),
}
