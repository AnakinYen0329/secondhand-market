// API 層：統一帶 JWT、錯誤訊息轉中文友善提示、下單帶 Idempotency-Key。
export interface Product {
  id: string
  title: string
  description: string
  price: number
  category: string
  condition: string
  sellerId: number
  sellerName: string
  imageUrls?: string[]
  sellerRating?: number | null
  sellerSalesCount?: number
  location?: string | null
  status: 'AVAILABLE' | 'RESERVED' | 'SOLD'
  createdAt: string
  updatedAt?: string
}

export interface Order {
  id: string
  productId: string
  buyerId: number
  sellerId: number
  title: string
  price: number
  status: 'CREATED' | 'SHIPPED' | 'COMPLETED' | 'CANCELLED'
  createdAt: string
  updatedAt?: string
  shippedAt?: string | null
  completedAt?: string | null
  cancelledAt?: string | null
}

export interface PageResponse<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

/** 後端分頁回應與舊版陣列回應都接受，統一取 content。 */
export function pageContent<T>(data: T[] | PageResponse<T>): T[] {
  return Array.isArray(data) ? data : data.content ?? []
}

export interface AuthUser {
  id: number
  username: string
  token: string
}

const BASE = import.meta.env.VITE_API_BASE_URL ?? ''
const AUTH_KEY = 'market-auth'

export function loadAuth(): AuthUser | null {
  try {
    const raw = localStorage.getItem(AUTH_KEY)
    return raw ? (JSON.parse(raw) as AuthUser) : null
  } catch {
    return null
  }
}

export function saveAuth(user: AuthUser | null) {
  if (user) localStorage.setItem(AUTH_KEY, JSON.stringify(user))
  else localStorage.removeItem(AUTH_KEY)
}

export class ApiError extends Error {
  status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

const MESSAGES: Record<string, string> = {
  'already purchased by someone else': '已被其他人買走了',
  'product not available': '商品已售出或已被預訂',
  'cannot buy your own product': '不能買自己上架的商品',
  'username taken': '帳號已被使用',
  'email taken': 'Email 已被使用',
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const auth = loadAuth()
  const headers: Record<string, string> = { ...(init.headers as Record<string, string>) }
  if (init.body) headers['Content-Type'] = 'application/json'
  if (auth) headers.Authorization = `Bearer ${auth.token}`
  let res: Response
  try {
    res = await fetch(`${BASE}${path}`, { ...init, headers })
  } catch {
    throw new ApiError(0, '連不上伺服器，請確認後端已啟動')
  }
  if (!res.ok) {
    let msg = `請求失敗（${res.status}）`
    try {
      const body = await res.json()
      const raw = body.message ?? body.error ?? ''
      const detail = Array.isArray(body.details) && body.details.length ? `（${body.details.join('；')}）` : ''
      msg = (MESSAGES[raw] ?? raw ?? msg) + detail
      if (res.status === 401) msg = '登入已過期，請重新登入'
      if (res.status === 403) msg = '沒有權限執行這個操作'
    } catch { /* 非 JSON 錯誤回應，保留預設訊息 */ }
    throw new ApiError(res.status, msg)
  }
  if (res.status === 204) return undefined as T
  return res.json() as Promise<T>
}

export const api = {
  async listProducts(keyword = '', category = '', page = 0, sort = 'newest', size = 24): Promise<Product[]> {
    const q = new URLSearchParams({ page: String(page), size: String(size), sort })
    if (keyword) q.set('keyword', keyword)
    if (category) q.set('category', category)
    return pageContent(await request<Product[] | PageResponse<Product>>(`/api/products?${q}`))
  },
  getProduct(id: string): Promise<Product> {
    return request(`/api/products/${id}`)
  },
  createProduct(body: { title: string; description: string; price: number; category: string; condition: string; imageUrls?: string[]; location?: string }): Promise<Product> {
    return request('/api/products', { method: 'POST', body: JSON.stringify(body) })
  },
  deleteProduct(id: string): Promise<void> {
    return request(`/api/products/${id}`, { method: 'DELETE' })
  },
  // 下單：每次點擊產生新的 Idempotency-Key，重送同一把 key 後端回同一訂單。
  buy(productId: string, idempotencyKey: string): Promise<{ orderId: string; status: string }> {
    return request(`/api/orders/${productId}`, {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
    })
  },
  async myOrders(): Promise<Order[]> {
    return pageContent(await request<Order[] | PageResponse<Order>>('/api/orders?page=0&size=50'))
  },
  async soldOrders(): Promise<Order[]> {
    return pageContent(await request<Order[] | PageResponse<Order>>('/api/orders/sold?page=0&size=50'))
  },
  cancelOrder(id: string): Promise<Order> {
    return request(`/api/orders/${id}/cancel`, { method: 'POST' })
  },
  shipOrder(id: string): Promise<Order> {
    return request(`/api/orders/${id}/ship`, { method: 'POST' })
  },
  completeOrder(id: string): Promise<Order> {
    return request(`/api/orders/${id}/complete`, { method: 'POST' })
  },
  login(username: string, password: string): Promise<AuthUser> {
    return request('/api/auth/login', { method: 'POST', body: JSON.stringify({ username, password }) })
  },
  register(username: string, email: string, password: string): Promise<AuthUser> {
    return request('/api/auth/register', { method: 'POST', body: JSON.stringify({ username, email, password }) })
  },
}

export function newIdempotencyKey(): string {
  return crypto.randomUUID()
}

export function formatPrice(price: number): string {
  return `NT$ ${Number(price).toLocaleString('zh-TW')}`
}

export const STATUS_LABEL: Record<Product['status'], string> = {
  AVAILABLE: '可購買',
  RESERVED: '已被預訂',
  SOLD: '已售出',
}

export const ORDER_STATUS_LABEL: Record<Order['status'], string> = {
  CREATED: '待出貨',
  SHIPPED: '已出貨',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
}

export function timeAgo(iso: string): string {
  const diff = Date.now() - new Date(iso).getTime()
  const min = Math.floor(diff / 60000)
  if (min < 1) return '剛剛'
  if (min < 60) return `${min} 分鐘前`
  const hr = Math.floor(min / 60)
  if (hr < 24) return `${hr} 小時前`
  const day = Math.floor(hr / 24)
  if (day < 30) return `${day} 天前`
  return new Date(iso).toLocaleDateString('zh-TW')
}
