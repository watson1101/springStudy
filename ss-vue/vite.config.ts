import { fileURLToPath, URL } from 'node:url'

import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'

// 前端开发服务器配置（融合微服务业务后的最终版本）
//
// 代理目标由环境变量 VITE_GATEWAY_TARGET 控制，便于两种联调场景切换：
//   1) 联调测试服务器（k3s）后端：VITE_GATEWAY_TARGET=http://192.168.0.27:30080
//   2) 联调本机启动的后端：        VITE_GATEWAY_TARGET=http://127.0.0.1:8000
//
// Vite dev server 的 proxy 属于「服务端转发」：浏览器只访问 localhost:3000，
// 由 Vite 进程把请求转发到目标网关，响应再原路返回浏览器，天然规避 CORS。
//
// 说明：保留 ss-vue 脚手架原有的 vueDevTools 插件与 @ 路径别名，
// 仅在其基础上叠加微服务联调需要的 /api、/sso 代理。
export default defineConfig(({ mode }) => {
  // loadEnv 第三个参数传空字符串，表示加载所有前缀的环境变量（含 VITE_GATEWAY_TARGET）
  const env = loadEnv(mode, process.cwd(), '')
  const gatewayTarget = env.VITE_GATEWAY_TARGET || 'http://192.168.0.27:30080'

  return {
    plugins: [
      vue(),
      vueDevTools(),
    ],
    resolve: {
      alias: {
        // '@' 指向 src 目录，与 tsconfig.app.json 中的 paths 配置保持一致
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    server: {
      port: 3000,
      proxy: {
        // 业务接口统一走网关
        '/api': {
          target: gatewayTarget,
          changeOrigin: true,
        },
        // SSO 入口路径（service-user 中 /sso/*），同样走网关
        '/sso': {
          target: gatewayTarget,
          changeOrigin: true,
        },
      },
    },
  }
})
