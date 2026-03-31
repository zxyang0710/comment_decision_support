import axios from 'axios'

/** 与后端 Result 一致：成功 code 为 1 或 200 */
const successCodes = [1, 200]

const service = axios.create({
  baseURL: import.meta.env.VITE_APP_BASE_API ?? '/dev-api',
  timeout: 10000
})

service.interceptors.response.use(
  (res) => {
    const code = res.data?.code
    if (successCodes.includes(code)) {
      return res.data
    }
    const msg = res.data?.msg ?? '请求失败'
    return Promise.reject(new Error(msg))
  },
  (err) => {
    const message = err.message === 'Network Error' ? '后端接口连接异常' : err.message
    return Promise.reject(new Error(message))
  }
)

export default service
