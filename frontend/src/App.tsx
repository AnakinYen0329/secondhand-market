import { useCallback, useEffect, useState } from 'react'
import {
  api, ApiError, formatPrice, loadAuth, newIdempotencyKey, saveAuth,
  ORDER_STATUS_LABEL, STATUS_LABEL, timeAgo,
  type AuthUser, type Order, type Product,
} from './api'

type Page = 'home' | 'detail' | 'auth' | 'orders' | 'sell'

const CATEGORIES = ['全部', '手機', '筆電', '平板', '遊戲', '耳機', '相機', '家電', '家具', '戶外', '運動', '單車', '音響', '周邊', '玩具']
const CONDITIONS = ['近全新', '九成新', '八成新', '七成新', '收藏品']
const PAGE_SIZE = 24

/* 分類佔位圖：色塊 + 線條圖示。沒有實拍圖時誠實呈現，不用假照片。 */
const CATEGORY_ART: Record<string, { bg: string; fg: string; path: string }> = {
  手機: { bg: '#e8eef4', fg: '#3d5a73', path: 'M9 3h6a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1Zm3 15h.01' },
  筆電: { bg: '#e9edf2', fg: '#45566b', path: 'M5 5h14v10H5zM3 19h18' },
  平板: { bg: '#e8eef4', fg: '#3d5a73', path: 'M6 3h12v18H6zM12 18h.01' },
  遊戲: { bg: '#eceaf4', fg: '#5b5480', path: 'M7 8h10a5 5 0 0 1 5 5c0 2-1.6 3.4-3.4 3.4-1 0-1.9-.5-2.6-1.4H8c-.7.9-1.6 1.4-2.6 1.4C3.6 16.4 2 15 2 13a5 5 0 0 1 5-5ZM8 11v4M6 13h4' },
  耳機: { bg: '#e6f0ee', fg: '#33665c', path: 'M4 15v-2a8 8 0 0 1 16 0v2M4 15h3v5H5a1 1 0 0 1-1-1Zm16 0h-3v5h2a1 1 0 0 0 1-1Z' },
  相機: { bg: '#eef0e6', fg: '#5c6636', path: 'M4 8h3l2-3h6l2 3h3v11H4zM12 16a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7Z' },
  家電: { bg: '#f2ece4', fg: '#75604a', path: 'M6 3h12v18H6zM6 10h12M9 6h.01' },
  家具: { bg: '#f2ebe6', fg: '#7a5c48', path: 'M6 11V6a3 3 0 0 1 3-3h6a3 3 0 0 1 3 3v5M4 13a2 2 0 0 1 4 0v2h8v-2a2 2 0 0 1 4 0v4H4zM6 21v-2M18 21v-2' },
  戶外: { bg: '#e7f0e6', fg: '#3f6b3a', path: 'M12 4 3 20h18L12 4Zm0 6-4 10h8l-4-10Z' },
  運動: { bg: '#e9f2e4', fg: '#4c7038', path: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18Zm-6-13c3 2 9 2 12 0M6 16c3-2 9-2 12 0' },
  單車: { bg: '#e6eef2', fg: '#38606e', path: 'M6 17a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm12 0a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM6 13l4-7h4l4 7M10 6h5' },
  音響: { bg: '#f0e9e4', fg: '#6e5540', path: 'M7 3h10v18H7zM12 16a3 3 0 1 0 0-6 3 3 0 0 0 0 6ZM12 7h.01' },
  周邊: { bg: '#e9edf2', fg: '#45566b', path: 'M4 7h16v10H4zM8 11h.01M12 11h.01M16 11h.01M8 15h8' },
  玩具: { bg: '#f4ecec', fg: '#7a4a4a', path: 'M12 3l2.5 5.5L20 10l-4 4 1 6-5-3-5 3 1-6-4-4 5.5-1.5L12 3Z' },
}
const DEFAULT_ART = { bg: '#eef1f4', fg: '#52606d', path: 'M4 8l8-4 8 4v8l-8 4-8-4V8Zm0 0 8 4 8-4M12 12v8' }

function CategoryArt({ category, large = false }: { category: string; large?: boolean }) {
  const art = CATEGORY_ART[category] ?? DEFAULT_ART
  return (
    <div className={large ? 'thumb large' : 'thumb'} style={{ background: art.bg }} aria-hidden>
      <svg viewBox="0 0 24 24" fill="none" stroke={art.fg} strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round">
        <path d={art.path} />
      </svg>
      <span style={{ color: art.fg }}>{category}</span>
    </div>
  )
}

function ProductThumb({ product, large = false }: { product: Product; large?: boolean }) {
  const url = product.imageUrls?.[0]
  if (url) return <img className={large ? 'thumbimg large' : 'thumbimg'} src={url} alt={product.title} loading="lazy" />
  return <CategoryArt category={product.category} large={large} />
}

function SellerLine({ product }: { product: Product }) {
  return (
    <div className="sellerline">
      <span className="avatar sm">{product.sellerName.slice(0, 1).toUpperCase()}</span>
      <span className="sellername">{product.sellerName}</span>
      {product.sellerRating != null && (
        <span className="rating">★ {product.sellerRating.toFixed(1)}
          {product.sellerSalesCount ? ` · 成交 ${product.sellerSalesCount}` : ''}</span>
      )}
    </div>
  )
}

export default function App() {
  const [page, setPage] = useState<Page>('home')
  const [user, setUser] = useState<AuthUser | null>(loadAuth)
  const [selected, setSelected] = useState<Product | null>(null)
  const [toast, setToast] = useState('')
  const [searchSignal, setSearchSignal] = useState(0)

  const notify = (msg: string) => {
    setToast(msg)
    window.setTimeout(() => setToast(''), 3500)
  }
  const logout = () => { saveAuth(null); setUser(null); setPage('home'); notify('已登出') }
  const requireLogin = (): boolean => {
    if (user) return true
    setPage('auth'); notify('請先登入'); return false
  }
  const goHome = () => { setPage('home'); setSearchSignal((n) => n + 1) }

  return (
    <div className="app">
      <header className="topbar">
        <div className="topbar-inner">
          <button className="logo" onClick={goHome}>二手市集</button>
          <nav className="topnav">
            <button className={page === 'home' ? 'active' : ''} onClick={goHome}>逛商品</button>
            <button className={page === 'sell' ? 'active' : ''} onClick={() => requireLogin() && setPage('sell')}>我要賣</button>
            <button className={page === 'orders' ? 'active' : ''} onClick={() => requireLogin() && setPage('orders')}>我的訂單</button>
          </nav>
          <div className="account">
            {user ? (
              <>
                <span className="avatar">{user.username.slice(0, 1).toUpperCase()}</span>
                <span className="username">{user.username}</span>
                <button className="ghost" onClick={logout}>登出</button>
              </>
            ) : (
              <button className="primary small" onClick={() => setPage('auth')}>登入／註冊</button>
            )}
          </div>
        </div>
      </header>

      <main className="container">
        {page === 'home' && (
          <HomePage key={searchSignal} onSelect={(p) => { setSelected(p); setPage('detail') }} />
        )}
        {page === 'detail' && selected && (
          <DetailPage product={selected} user={user} onBack={() => setPage('home')}
            onRequireLogin={requireLogin} onBought={() => setPage('orders')} notify={notify} />
        )}
        {page === 'auth' && (
          <AuthPage onDone={(u) => { saveAuth(u); setUser(u); setPage('home'); notify(`歡迎回來，${u.username}`) }} />
        )}
        {page === 'orders' && user && <OrdersPage notify={notify} />}
        {page === 'sell' && user && (
          <SellPage onDone={() => { setPage('home'); notify('商品已上架') }} />
        )}
      </main>

      <footer className="footer">
        <p>二手市集 — 每件商品只有一件，售出即下架。交易前請確認商品狀況，建議面交或使用平台保障流程。</p>
      </footer>

      <nav className="bottomnav">
        <button className={page === 'home' ? 'active' : ''} onClick={goHome}>逛商品</button>
        <button className={page === 'sell' ? 'active' : ''} onClick={() => requireLogin() && setPage('sell')}>我要賣</button>
        <button className={page === 'orders' ? 'active' : ''} onClick={() => requireLogin() && setPage('orders')}>訂單</button>
        <button className={page === 'auth' ? 'active' : ''} onClick={() => (user ? logout() : setPage('auth'))}>
          {user ? '登出' : '登入'}
        </button>
      </nav>

      {toast && <div className="toast" role="status">{toast}</div>}
    </div>
  )
}

function HomePage({ onSelect }: { onSelect: (p: Product) => void }) {
  const [products, setProducts] = useState<Product[]>([])
  const [keyword, setKeyword] = useState('')
  const [appliedKeyword, setAppliedKeyword] = useState('')
  const [category, setCategory] = useState('全部')
  const [sort, setSort] = useState('newest')
  const [page, setPage] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [loading, setLoading] = useState(true)
  const [loadingMore, setLoadingMore] = useState(false)
  const [error, setError] = useState('')

  const load = useCallback(async (kw: string, cat: string, sortBy: string) => {
    setLoading(true); setError('')
    try {
      const items = await api.listProducts(kw, cat === '全部' ? '' : cat, 0, sortBy, PAGE_SIZE)
      setProducts(items); setPage(0); setHasMore(items.length === PAGE_SIZE)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : '載入失敗，請稍後再試')
    } finally { setLoading(false) }
  }, [])

  useEffect(() => { void load(appliedKeyword, category, sort) }, [load, appliedKeyword, category, sort])

  const loadMore = async () => {
    setLoadingMore(true)
    try {
      const next = page + 1
      const items = await api.listProducts(appliedKeyword, category === '全部' ? '' : category, next, sort, PAGE_SIZE)
      setProducts((prev) => [...prev, ...items]); setPage(next); setHasMore(items.length === PAGE_SIZE)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : '載入失敗，請稍後再試')
    } finally { setLoadingMore(false) }
  }

  const clearFilters = () => { setKeyword(''); setAppliedKeyword(''); setCategory('全部') }

  return (
    <section>
      <div className="searchbar">
        <input aria-label="搜尋商品" placeholder="搜尋二手好物，例如 iPhone、Switch、機械鍵盤"
          value={keyword} onChange={(e) => setKeyword(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && setAppliedKeyword(keyword.trim())} />
        <button className="primary" onClick={() => setAppliedKeyword(keyword.trim())}>搜尋</button>
      </div>

      <div className="categorybar" role="tablist" aria-label="商品分類">
        {CATEGORIES.map((c) => (
          <button key={c} role="tab" aria-selected={category === c}
            className={category === c ? 'catchip active' : 'catchip'}
            onClick={() => setCategory(c)}>{c}</button>
        ))}
      </div>

      <div className="listhead">
        <h1>{category === '全部' ? '最新上架' : category}
          {appliedKeyword && <span className="muted"> · 「{appliedKeyword}」</span>}</h1>
        <label className="sortlabel">排序
          <select aria-label="排序方式" value={sort} onChange={(e) => setSort(e.target.value)}>
            <option value="newest">最新上架</option>
            <option value="priceAsc">價格低到高</option>
            <option value="priceDesc">價格高到低</option>
          </select>
        </label>
      </div>

      {loading && (
        <div className="grid" aria-label="載入中">
          {Array.from({ length: 10 }).map((_, i) => (
            <div key={i} className="card skeleton"><div className="sk-thumb" /><div className="sk-line" /><div className="sk-line short" /></div>
          ))}
        </div>
      )}

      {!loading && error && (
        <div className="empty">
          <p className="empty-title">商品載入失敗</p>
          <p className="muted">{error}</p>
          <button className="primary" onClick={() => void load(appliedKeyword, category, sort)}>重新載入</button>
        </div>
      )}

      {!loading && !error && products.length === 0 && (
        <div className="empty">
          <p className="empty-title">找不到符合的商品</p>
          <p className="muted">換個關鍵字，或清除分類篩選看看。</p>
          <button className="ghost bordered" onClick={clearFilters}>清除篩選</button>
        </div>
      )}

      {!loading && products.length > 0 && (
        <>
          <div className="grid">
            {products.map((p) => (
              <button key={p.id} className="card" onClick={() => onSelect(p)}>
                <div className="thumbwrap">
                  <ProductThumb product={p} />
                  <span className="condition-badge">{p.condition}</span>
                  {p.status !== 'AVAILABLE' && <span className="sold-overlay">{STATUS_LABEL[p.status]}</span>}
                </div>
                <div className="cardbody">
                  <div className="cardtitle">{p.title}</div>
                  <div className="price">{formatPrice(p.price)}</div>
                  <SellerLine product={p} />
                  <div className="cardmeta">{p.location ? `${p.location} · ` : ''}{timeAgo(p.createdAt)}</div>
                </div>
              </button>
            ))}
          </div>
          {hasMore && (
            <div className="loadmore">
              <button className="ghost bordered" disabled={loadingMore} onClick={() => void loadMore()}>
                {loadingMore ? '載入中…' : '載入更多商品'}
              </button>
            </div>
          )}
        </>
      )}
    </section>
  )
}

function DetailPage({ product, user, onBack, onRequireLogin, onBought, notify }: {
  product: Product; user: AuthUser | null; onBack: () => void
  onRequireLogin: () => boolean; onBought: () => void; notify: (m: string) => void
}) {
  const [current, setCurrent] = useState(product)
  const [buying, setBuying] = useState(false)
  const [result, setResult] = useState('')
  const isMine = user?.id === current.sellerId
  const available = current.status === 'AVAILABLE'

  const refresh = async () => {
    try { setCurrent(await api.getProduct(current.id)) } catch { /* 保持原狀態 */ }
  }

  const buy = async () => {
    if (!onRequireLogin()) return
    setBuying(true); setResult('')
    try {
      await api.buy(current.id, newIdempotencyKey())
      setResult('購買成功，訂單建立中，可到「我的訂單」查看。')
      notify('購買成功')
      window.setTimeout(onBought, 1200)
    } catch (e) {
      setResult(e instanceof ApiError ? e.message : '下單失敗，請稍後再試')
      if (e instanceof ApiError && e.status === 409) void refresh()
    } finally { setBuying(false) }
  }

  const remove = async () => {
    if (!window.confirm('確定下架這件商品？')) return
    try { await api.deleteProduct(current.id); notify('商品已下架'); onBack() }
    catch (e) { setResult(e instanceof ApiError ? e.message : '下架失敗') }
  }

  return (
    <section className="detail">
      <button className="ghost back" onClick={onBack}>← 返回列表</button>
      <div className="detail-grid">
        <div className="detail-media">
          <div className="thumbwrap">
            <ProductThumb product={current} large />
            {current.status !== 'AVAILABLE' && <span className="sold-overlay">{STATUS_LABEL[current.status]}</span>}
          </div>
          {!current.imageUrls?.length && <p className="muted small">賣家尚未上傳實拍照片，圖示為分類示意。</p>}
        </div>

        <div className="detail-info">
          <h1>{current.title}</h1>
          <div className="detail-price-row">
            <span className="price big">{formatPrice(current.price)}</span>
            <span className={available ? 'badge ok' : 'badge sold'}>{STATUS_LABEL[current.status]}</span>
          </div>

          <dl className="specs">
            <div><dt>新舊程度</dt><dd>{current.condition}</dd></div>
            <div><dt>分類</dt><dd>{current.category}</dd></div>
            {current.location && <div><dt>交易地點</dt><dd>{current.location}</dd></div>}
            <div><dt>上架時間</dt><dd>{new Date(current.createdAt).toLocaleString('zh-TW')}</dd></div>
            <div><dt>庫存</dt><dd>1 件（售出即下架）</dd></div>
          </dl>

          <div className="sellercard">
            <SellerLine product={current} />
            <span className="muted small">賣家</span>
          </div>

          {result && <p className={result.startsWith('購買成功') ? 'success' : 'error'} role="status">{result}</p>}

          {isMine ? (
            <button className="danger wide" onClick={() => void remove()}>下架商品</button>
          ) : (
            <button className="primary wide buy" disabled={!available || buying} onClick={() => void buy()}>
              {buying ? '處理中…' : available ? '立即購買' : STATUS_LABEL[current.status]}
            </button>
          )}
          <p className="muted small">下單後商品即被保留，其他買家無法再購買；取消訂單後商品會重新上架。</p>
        </div>
      </div>

      <div className="description">
        <h2>商品說明</h2>
        <p>{current.description || '賣家沒有填寫說明，購買前建議先確認商品狀況。'}</p>
      </div>
    </section>
  )
}

function AuthPage({ onDone }: { onDone: (u: AuthUser) => void }) {
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [username, setUsername] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [showPw, setShowPw] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const submit = async () => {
    setError('')
    if (username.trim().length < 3) return setError('帳號至少 3 個字')
    if (mode === 'register' && !/^\S+@\S+\.\S+$/.test(email)) return setError('請輸入正確的 email 格式')
    if (password.length < 8) return setError('密碼至少 8 個字')
    setBusy(true)
    try {
      const u = mode === 'login'
        ? await api.login(username.trim(), password)
        : await api.register(username.trim(), email.trim(), password)
      onDone(u)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : '登入失敗，請稍後再試')
    } finally { setBusy(false) }
  }

  return (
    <section className="formcard">
      <h1>{mode === 'login' ? '登入二手市集' : '註冊帳號'}</h1>
      <p className="muted">登入後可購買、上架與管理訂單。</p>
      <label>帳號<input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" placeholder="輸入帳號" /></label>
      {mode === 'register' && (
        <label>Email<input value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" placeholder="you@example.com" /></label>
      )}
      <label>密碼
        <span className="pwrow">
          <input type={showPw ? 'text' : 'password'} value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'} placeholder="至少 8 個字" />
          <button type="button" className="ghost bordered" onClick={() => setShowPw(!showPw)}>{showPw ? '隱藏' : '顯示'}</button>
        </span>
      </label>
      {error && <p className="error" role="alert">{error}</p>}
      <button className="primary wide" disabled={busy} onClick={() => void submit()}>
        {busy ? '處理中…' : mode === 'login' ? '登入' : '註冊'}
      </button>
      <button className="ghost wide" onClick={() => setMode(mode === 'login' ? 'register' : 'login')}>
        {mode === 'login' ? '還沒有帳號？立即註冊' : '已有帳號？登入'}
      </button>
      <p className="muted center small">示範帳號 demo / demo1234</p>
    </section>
  )
}

const TIMELINE: { status: Order['status']; label: string }[] = [
  { status: 'CREATED', label: '訂單成立' },
  { status: 'SHIPPED', label: '賣家出貨' },
  { status: 'COMPLETED', label: '交易完成' },
]

function OrderTimeline({ order }: { order: Order }) {
  if (order.status === 'CANCELLED') {
    return <p className="muted small">訂單已取消{order.cancelledAt ? ` · ${new Date(order.cancelledAt).toLocaleString('zh-TW')}` : ''}，商品已釋放。</p>
  }
  const currentIdx = TIMELINE.findIndex((s) => s.status === order.status)
  const times: Record<string, string | null | undefined> = {
    CREATED: order.createdAt, SHIPPED: order.shippedAt, COMPLETED: order.completedAt,
  }
  return (
    <ol className="timeline">
      {TIMELINE.map((step, i) => (
        <li key={step.status} className={i <= currentIdx ? 'done' : ''}>
          <span className="dot" />
          <span>{step.label}</span>
          {times[step.status] && <time>{new Date(times[step.status]!).toLocaleString('zh-TW')}</time>}
        </li>
      ))}
    </ol>
  )
}

function OrdersPage({ notify }: { notify: (m: string) => void }) {
  const [tab, setTab] = useState<'bought' | 'sold'>('bought')
  const [orders, setOrders] = useState<Order[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const load = useCallback(async () => {
    setLoading(true); setError('')
    try { setOrders(tab === 'bought' ? await api.myOrders() : await api.soldOrders()) }
    catch (e) { setError(e instanceof ApiError ? e.message : '載入失敗，請稍後再試') }
    finally { setLoading(false) }
  }, [tab])

  useEffect(() => { void load() }, [load])

  const act = async (fn: () => Promise<Order>, confirmMsg: string, doneMsg: string) => {
    if (!window.confirm(confirmMsg)) return
    try { await fn(); notify(doneMsg); void load() }
    catch (e) { setError(e instanceof ApiError ? e.message : '操作失敗，請稍後再試') }
  }

  return (
    <section>
      <h1 className="page-title">我的訂單</h1>
      <div className="tabs">
        <button className={tab === 'bought' ? 'tab active' : 'tab'} onClick={() => setTab('bought')}>我買的</button>
        <button className={tab === 'sold' ? 'tab active' : 'tab'} onClick={() => setTab('sold')}>我賣的</button>
      </div>

      {loading && (
        <div className="list" aria-label="載入中">
          {Array.from({ length: 3 }).map((_, i) => <div key={i} className="order skeleton"><div className="sk-line" /><div className="sk-line short" /></div>)}
        </div>
      )}
      {!loading && error && (
        <div className="empty"><p className="empty-title">訂單載入失敗</p><p className="muted">{error}</p>
          <button className="primary" onClick={() => void load()}>重新載入</button></div>
      )}
      {!loading && !error && orders.length === 0 && (
        <div className="empty">
          <p className="empty-title">{tab === 'bought' ? '還沒有購買紀錄' : '還沒有售出紀錄'}</p>
          <p className="muted">{tab === 'bought' ? '下單後訂單會出現在這裡，建單約需數秒。' : '商品售出後，訂單會出現在這裡。'}</p>
        </div>
      )}

      <div className="list">
        {orders.map((o) => (
          <article key={o.id} className="order">
            <div className="order-head">
              <div>
                <div className="cardtitle">{o.title}</div>
                <div className="muted small">訂單編號 {o.id.slice(0, 8)} · {new Date(o.createdAt).toLocaleString('zh-TW')}</div>
              </div>
              <div className="order-side">
                <span className="price">{formatPrice(o.price)}</span>
                <span className={o.status === 'CANCELLED' ? 'badge sold' : o.status === 'COMPLETED' ? 'badge ok' : 'badge pending'}>
                  {ORDER_STATUS_LABEL[o.status]}
                </span>
              </div>
            </div>
            <OrderTimeline order={o} />
            <div className="order-actions">
              {tab === 'bought' && o.status === 'CREATED' && (
                <button className="ghost bordered" onClick={() => void act(
                  () => api.cancelOrder(o.id), '確定取消這筆訂單？商品會釋放回可購買。', '訂單已取消')}>取消訂單</button>
              )}
              {tab === 'sold' && o.status === 'CREATED' && (
                <button className="primary small" onClick={() => void act(
                  () => api.shipOrder(o.id), '確認已出貨？', '已標記出貨')}>標記出貨</button>
              )}
              {tab === 'bought' && o.status === 'SHIPPED' && (
                <button className="primary small" onClick={() => void act(
                  () => api.completeOrder(o.id), '確認收到商品並完成交易？', '交易完成')}>確認完成</button>
              )}
            </div>
          </article>
        ))}
      </div>
    </section>
  )
}

function SellPage({ onDone }: { onDone: () => void }) {
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [price, setPrice] = useState('')
  const [category, setCategory] = useState('手機')
  const [condition, setCondition] = useState('九成新')
  const [imageUrl, setImageUrl] = useState('')
  const [location, setLocation] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const submit = async () => {
    setError('')
    const p = Number(price)
    if (!title.trim()) return setError('請填商品名稱')
    if (!Number.isFinite(p) || p <= 0) return setError('價格要大於 0')
    if (imageUrl.trim() && !/^https?:\/\/.+/.test(imageUrl.trim())) return setError('圖片網址需以 http:// 或 https:// 開頭')
    setBusy(true)
    try {
      await api.createProduct({
        title: title.trim(), description: description.trim(), price: p, category, condition,
        imageUrls: imageUrl.trim() ? [imageUrl.trim()] : [],
        location: location.trim() || undefined,
      })
      onDone()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : '上架失敗，請稍後再試')
    } finally { setBusy(false) }
  }

  return (
    <section className="formcard wide-form">
      <h1>上架二手商品</h1>
      <p className="muted">每件商品只有一件，售出後自動下架。請如實填寫狀況與配件。</p>
      <label>商品名稱<input value={title} maxLength={100} onChange={(e) => setTitle(e.target.value)} placeholder="例如：iPhone 13 128G 藍色" /></label>
      <div className="formgrid">
        <label>價格（NT$）<input inputMode="numeric" value={price} onChange={(e) => setPrice(e.target.value)} placeholder="14500" /></label>
        <label>交易地點<input value={location} maxLength={60} onChange={(e) => setLocation(e.target.value)} placeholder="例如：台北市大安區" /></label>
        <label>分類
          <select value={category} onChange={(e) => setCategory(e.target.value)}>
            {CATEGORIES.filter((c) => c !== '全部').map((c) => <option key={c}>{c}</option>)}
          </select>
        </label>
        <label>新舊程度
          <select value={condition} onChange={(e) => setCondition(e.target.value)}>
            {CONDITIONS.map((c) => <option key={c}>{c}</option>)}
          </select>
        </label>
      </div>
      <label>商品圖片網址（選填）<input value={imageUrl} onChange={(e) => setImageUrl(e.target.value)} placeholder="https://…（未填將顯示分類圖示）" /></label>
      <label>商品說明<textarea value={description} maxLength={2000} onChange={(e) => setDescription(e.target.value)}
        placeholder="使用狀況、配件、保固、面交方式…" rows={5} /></label>
      {error && <p className="error" role="alert">{error}</p>}
      <button className="primary wide" disabled={busy} onClick={() => void submit()}>{busy ? '上架中…' : '確認上架'}</button>
    </section>
  )
}
