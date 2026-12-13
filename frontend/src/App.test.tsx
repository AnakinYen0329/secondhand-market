import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { api, formatPrice, saveAuth, type Product } from './api'

vi.mock('./api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api')>()
  return {
    ...actual,
    api: {
      listProducts: vi.fn(), getProduct: vi.fn(), createProduct: vi.fn(), deleteProduct: vi.fn(),
      buy: vi.fn(), myOrders: vi.fn(), soldOrders: vi.fn(), cancelOrder: vi.fn(), shipOrder: vi.fn(), completeOrder: vi.fn(),
      login: vi.fn(), register: vi.fn(),
    },
  }
})

const product: Product = {
  id: 'p1', title: 'iPhone 13 128G', description: '電池健康度 89%', price: 14500,
  category: '手機', condition: '九成新', sellerId: 2, sellerName: 'seller',
  status: 'AVAILABLE', createdAt: '2026-12-13T00:00:00Z', sellerRating: 4.8, sellerSalesCount: 23, location: '台北市大安區',
}

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
  vi.mocked(api.listProducts).mockResolvedValue([product])
})

describe('二手市集前端', () => {
  it('商品列表顯示名稱、價格與可購買狀態', async () => {
    render(<App />)
    expect(await screen.findByText('iPhone 13 128G')).toBeInTheDocument()
    expect(screen.getByText('NT$ 14,500')).toBeInTheDocument()
    expect(screen.getByText(/★ 4.8/)).toBeInTheDocument()
    expect(screen.getByText(/台北市大安區/)).toBeInTheDocument()
  })

  it('搜尋與分類帶參數查商品', async () => {
    render(<App />)
    await screen.findByText('iPhone 13 128G')
    fireEvent.change(screen.getByLabelText('搜尋商品'), { target: { value: 'iPhone' } })
    fireEvent.click(screen.getByRole('button', { name: '搜尋' }))
    await waitFor(() => expect(api.listProducts).toHaveBeenCalledWith('iPhone', '', 0, 'newest', 24))
    fireEvent.click(screen.getByRole('tab', { name: '手機' }))
    await waitFor(() => expect(api.listProducts).toHaveBeenCalledWith('iPhone', '手機', 0, 'newest', 24))
  })

  it('已售出商品顯示已售出且不能購買', async () => {
    vi.mocked(api.listProducts).mockResolvedValue([{ ...product, status: 'SOLD' }])
    render(<App />)
    fireEvent.click(await screen.findByText('iPhone 13 128G'))
    expect(screen.getAllByText('已售出').length).toBeGreaterThan(0)
    expect(screen.getByRole('button', { name: '已售出' })).toBeDisabled()
  })

  it('未登入下單先導向登入頁', async () => {
    render(<App />)
    fireEvent.click(await screen.findByText('iPhone 13 128G'))
    fireEvent.click(screen.getByRole('button', { name: /立即購買/ }))
    expect(await screen.findByText('示範帳號 demo / demo1234')).toBeInTheDocument()
    expect(api.buy).not.toHaveBeenCalled()
  })

  it('登入後下單帶 Idempotency-Key 並顯示購買成功', async () => {
    saveAuth({ id: 1, username: 'demo', token: 't' })
    vi.mocked(api.buy).mockResolvedValue({ orderId: 'o1', status: 'ACCEPTED' })
    vi.mocked(api.myOrders).mockResolvedValue([])
    render(<App />)
    fireEvent.click(await screen.findByText('iPhone 13 128G'))
    fireEvent.click(screen.getByRole('button', { name: /立即購買/ }))
    expect((await screen.findAllByText(/購買成功/)).length).toBeGreaterThan(0)
    const key = vi.mocked(api.buy).mock.calls[0][1]
    expect(api.buy).toHaveBeenCalledWith('p1', expect.any(String))
    expect(key.length).toBeGreaterThan(10)
  })

  it('下單被搶走顯示已被其他人買走', async () => {
    const { ApiError } = await import('./api')
    saveAuth({ id: 1, username: 'demo', token: 't' })
    vi.mocked(api.buy).mockRejectedValue(new ApiError(409, '已被其他人買走了'))
    vi.mocked(api.getProduct).mockResolvedValue({ ...product, status: 'RESERVED' })
    render(<App />)
    fireEvent.click(await screen.findByText('iPhone 13 128G'))
    fireEvent.click(screen.getByRole('button', { name: /立即購買/ }))
    expect(await screen.findByText('已被其他人買走了')).toBeInTheDocument()
  })

  it('登入表單驗證密碼長度', async () => {
    render(<App />)
    fireEvent.click(screen.getAllByRole('button', { name: '登入／註冊' })[0])
    const inputs = document.querySelectorAll('input')
    fireEvent.change(inputs[0], { target: { value: 'demo' } })
    fireEvent.change(inputs[1], { target: { value: 'short' } })
    fireEvent.click(document.querySelector('.formcard button.primary')!)
    expect(await screen.findByText('密碼至少 8 個字')).toBeInTheDocument()
    expect(api.login).not.toHaveBeenCalled()
  })

  it('我的訂單可取消並重新載入', async () => {
    saveAuth({ id: 1, username: 'demo', token: 't' })
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    const order = {
      id: 'order-1234', productId: 'p1', buyerId: 1, sellerId: 2,
      title: 'iPhone 13 128G', price: 14500, status: 'CREATED' as const,
      createdAt: '2026-12-13T00:00:00Z',
    }
    vi.mocked(api.myOrders).mockResolvedValueOnce([order]).mockResolvedValueOnce([])
    vi.mocked(api.cancelOrder).mockResolvedValue({ ...order, status: 'CANCELLED' })
    render(<App />)
    fireEvent.click(screen.getAllByRole('button', { name: '我的訂單' })[0])
    expect(await screen.findByText('待出貨')).toBeInTheDocument()
    expect(screen.getByText('訂單成立')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '取消訂單' }))
    await waitFor(() => expect(api.cancelOrder).toHaveBeenCalledWith('order-1234'))
    expect(await screen.findByText('還沒有購買紀錄')).toBeInTheDocument()
  })

  it('上架商品送出正確欄位', async () => {
    saveAuth({ id: 1, username: 'demo', token: 't' })
    vi.mocked(api.createProduct).mockResolvedValue(product)
    render(<App />)
    fireEvent.click(screen.getAllByRole('button', { name: '我要賣' })[0])
    fireEvent.change(screen.getByPlaceholderText(/iPhone 13/), { target: { value: '二手鍵盤' } })
    fireEvent.change(screen.getByPlaceholderText('14500'), { target: { value: '1800' } })
    fireEvent.click(document.querySelector('.formcard button.primary')!)
    await waitFor(() => expect(api.createProduct).toHaveBeenCalledWith(
      expect.objectContaining({ title: '二手鍵盤', price: 1800, category: '手機' }),
    ))
  })

  it('formatPrice 千分位', () => {
    expect(formatPrice(14500)).toBe('NT$ 14,500')
  })

  it('無商品顯示空狀態與清除篩選', async () => {
    vi.mocked(api.listProducts).mockResolvedValue([])
    render(<App />)
    expect(await screen.findByText('找不到符合的商品')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '清除篩選' })).toBeInTheDocument()
  })

  it('賣家可標記出貨', async () => {
    saveAuth({ id: 2, username: 'seller', token: 't' })
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    const order = {
      id: 'order-5678', productId: 'p1', buyerId: 1, sellerId: 2,
      title: 'iPhone 13 128G', price: 14500, status: 'CREATED' as const,
      createdAt: '2026-12-13T00:00:00Z',
    }
    vi.mocked(api.soldOrders).mockResolvedValue([order])
    vi.mocked(api.shipOrder).mockResolvedValue({ ...order, status: 'SHIPPED' })
    render(<App />)
    fireEvent.click(screen.getAllByRole('button', { name: '我的訂單' })[0])
    fireEvent.click(await screen.findByRole('button', { name: '我賣的' }))
    fireEvent.click(await screen.findByRole('button', { name: '標記出貨' }))
    await waitFor(() => expect(api.shipOrder).toHaveBeenCalledWith('order-5678'))
  })
})
