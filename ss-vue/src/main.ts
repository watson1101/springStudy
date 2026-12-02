// 应用入口：融合微服务业务后的最终版本
//
// 与原脚手架模板相比，这里额外做了三件事：
//   1. 注册 Element Plus 组件库（业务页面大量使用 el-container / el-menu / el-table 等组件）
//   2. 引入 Element Plus 全局样式（否则组件无样式）
//   3. 挂载 vue-router 路由（12 个业务页面 + 登录鉴权守卫）
//
// 说明：router.js、api/http.js 及各 views/*.vue 的 <script setup> 均为 JS 写法，
// Vite 原生支持 JS/TS 混用；tsconfig.app.json 已开启 allowJs，类型检查不会因此报错。
import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import App from './App.vue'
import router from './router'

// 创建 Vue 应用实例，依次注册插件后挂载到 index.html 的 #app 节点
const app = createApp(App)
app.use(ElementPlus) // Element Plus 组件库
app.use(router) // 路由（含登录守卫）
app.mount('#app')
