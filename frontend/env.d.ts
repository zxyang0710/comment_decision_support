/// <reference types="vite/client" />

// 让 TypeScript 认识 .vue 文件
declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<{}, {}, any>
  export default component
}

// 可选：扩展环境变量类型
interface ImportMetaEnv {
  readonly VITE_APP_BASE_API?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
