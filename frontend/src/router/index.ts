import { createRouter, createWebHistory } from 'vue-router'

const Login = () => import('@/views/Login.vue')
const MainLayout = () => import('@/layouts/MainLayout.vue')

const Home = () => import('@/views/Home.vue')
const CommentList = () => import('@/views/CommentList.vue')
const CommentUpload = () => import('@/views/CommentUpload.vue')
const Settings = () => import('@/views/Settings.vue')

// 预留页面：综合建议
const Insights = () => import('@/views/Insights.vue')

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'Login',
      component: Login
    },
    {
      path: '/',
      component: MainLayout,
      meta: { requiresAuth: true },
      children: [
        {
          path: '',
          name: 'Home',
          component: Home
        },
        {
          path: 'comment/upload',
          name: 'CommentUpload',
          component: CommentUpload
        },
        {
          path: 'comments',
          name: 'CommentList',
          component: CommentList
        },
        {
          path: 'insights',
          name: 'Insights',
          component: Insights
        },
        {
          path: 'settings',
          name: 'Settings',
          component: Settings
        }
      ]
    }
  ]
})

router.beforeEach((to, _from, next) => {
  const token = localStorage.getItem('token')

  if (to.meta.requiresAuth && !token) {
    next('/login')
  } else if (to.path === '/login' && token) {
    next('/')
  } else {
    next()
  }
})

export default router
