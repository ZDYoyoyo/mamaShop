import { SHOP } from '@/config/shop'
import { createRouter, createWebHistory } from 'vue-router'
import HomeView from '@/views/HomeView.vue'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import { handleChunkLoadError } from './chunkError'
import { authGuard } from './guards'

/**
 * 路由：網址 → 頁面元件。
 *
 * createWebHistory：網址長得像 /products/1（不是 /#/products/1）。
 * 正式環境的 Nginx 要設定「找不到檔案就回傳 index.html」（D03），否則直接打開 /products/1 會 404。
 *
 * 除了首頁，其他頁面用 () => import(...) 延遲載入：使用者進到那一頁才下載程式，首頁比較快。
 * 需要登入的頁面加上 meta: { requiresAuth: true }（見 guards.js）。
 */
export const routes = [
  {
    path: '/',
    name: 'home',
    component: HomeView,
  },
  {
    path: '/products',
    name: 'products',
    component: () => import('@/views/ProductListView.vue'),
  },
  {
    // (\\d+)：只接受數字，/products/abc 會落到 404 頁
    path: '/products/:id(\\d+)',
    name: 'product-detail',
    component: () => import('@/views/ProductDetailView.vue'),
    // 把路由參數 id 當成元件的 props 傳入，元件不用自己讀 route.params
    props: true,
  },
  {
    path: '/cart',
    name: 'cart',
    component: () => import('@/views/CartView.vue'),
  },
  {
    path: '/checkout',
    name: 'checkout',
    component: () => import('@/views/CheckoutView.vue'),
    meta: { requiresAuth: true },
  },
  {
    path: '/checkout/complete/:orderNo',
    name: 'checkout-complete',
    component: () => import('@/views/CheckoutCompleteView.vue'),
    props: true,
    meta: { requiresAuth: true },
  },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('@/views/OrdersView.vue'),
    meta: { requiresAuth: true },
  },
  {
    path: '/orders/:orderNo',
    name: 'order-detail',
    component: () => import('@/views/OrderDetailView.vue'),
    props: true,
    meta: { requiresAuth: true },
  },
  {
    // 隱私權政策（D08）：不用登入就能看
    path: '/privacy',
    name: 'privacy',
    component: () => import('@/views/PrivacyView.vue'),
  },
  {
    path: '/terms',
    name: 'terms',
    component: () => import('@/views/TermsView.vue'),
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { guestOnly: true },
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/RegisterView.vue'),
    meta: { guestOnly: true },
  },
  {
    // 後台：AdminLayout 是外框，子路由顯示在它裡面的 <RouterView />。
    // meta 會由子路由繼承（to.meta 是所有符合的路由 meta 合併），所以只要標在這裡。
    // 後台的程式和前台分開打包：一般顧客不會下載到後台的程式。
    path: '/admin',
    component: () => import('@/layouts/AdminLayout.vue'),
    meta: { requiresAuth: true, requiresAdmin: true, layout: 'admin' },
    children: [
      {
        path: '',
        name: 'admin-home',
        component: () => import('@/views/admin/AdminHomeView.vue'),
      },
      {
        path: 'orders',
        name: 'admin-orders',
        component: () => import('@/views/admin/AdminOrdersView.vue'),
      },
      {
        path: 'orders/:orderNo',
        name: 'admin-order-detail',
        component: () => import('@/views/admin/AdminOrderDetailView.vue'),
        props: true,
        meta: { menu: 'admin-orders' },
      },
      {
        path: 'products',
        name: 'admin-products',
        component: () => import('@/views/admin/AdminProductsView.vue'),
      },
      {
        path: 'products/new',
        name: 'admin-product-new',
        component: () => import('@/views/admin/AdminProductFormView.vue'),
        // menu：左側選單要亮哪一項（新增、編輯頁都算「商品」）
        meta: { menu: 'admin-products' },
      },
      {
        path: 'products/:id(\\d+)/edit',
        name: 'admin-product-edit',
        component: () => import('@/views/admin/AdminProductFormView.vue'),
        props: true,
        meta: { menu: 'admin-products' },
      },
      {
        path: 'categories',
        name: 'admin-categories',
        component: () => import('@/views/admin/AdminCategoriesView.vue'),
      },
      {
        path: 'shipping',
        name: 'admin-shipping',
        component: () => import('@/views/admin/AdminShippingView.vue'),
      },
      {
        path: 'traffic',
        name: 'admin-traffic',
        component: () => import('@/views/admin/AdminTrafficView.vue'),
      },
      {
        path: 'accounts',
        name: 'admin-accounts',
        component: () => import('@/views/admin/AdminAccountsView.vue'),
      },
    ],
  },
  {
    // 其他所有網址
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  // 換頁時捲到最上面；按「上一頁」時回到原本捲動的位置。同一頁只改 query（換分頁）也捲到最上面
  scrollBehavior(to, from, savedPosition) {
    return savedPosition ?? { top: 0 }
  },
})

// 每次換頁之前檢查登入狀態（guards.js）
router.beforeEach(authGuard)

// 每次換頁先把標題設回網站名稱，需要的頁面（例如商品詳情）再自己改
router.afterEach(() => {
  document.title = SHOP.name
})

// 換頁時頁面程式下載失敗（網路不穩、剛部署新版本）：重新整理或顯示錯誤（chunkError.js）
router.onError((error, to) => {
  handleChunkLoadError(error, to, {
    storage: sessionStorageOrNull(),
    reload: (url) => window.location.assign(url),
    notify: (message) => ElMessage.error(message),
  })
})

// 瀏覽器封鎖儲存空間時，光是讀 window.sessionStorage 就會丟出例外
function sessionStorageOrNull() {
  try {
    return window.sessionStorage
  } catch {
    return null
  }
}

export default router
