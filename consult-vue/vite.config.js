import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 后端真实接口路径为 /admin/** 与 /user/**，dev server 通过 /api 代理到 127.0.0.1:8090 并去掉 /api 前缀
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    host: '0.0.0.0',
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8090',
        changeOrigin: true,
        ws: false,
        // 开发环境下 Vite 代理默认不缓冲响应体，/user/consult/stream 的 SSE 可以直接透传。
        // 但生产环境用 nginx 反向代理 /api 时，必须显式关闭缓冲与压缩，否则 token 会被攒够一个
        // buffer（默认 4k/8k）才下发，表现为「回答要等很久才一次性冒出来」：
        //   proxy_buffering off;
        //   proxy_cache off;
        //   proxy_read_timeout 300s;   # >= 后端 spring 的 stream-timeout=300000ms
        //   proxy_send_timeout 300s;
        //   gzip off;                  # SSE 不能 gzip（压缩会缓冲整个响应）
        //   chunked_transfer_encoding on;
        //   add_header X-Accel-Buffering no;   # 兜底：让 nginx 不缓冲流式响应
        // 完整示例见 consult-vue/nginx.conf.example。
        rewrite: (path) => path.replace(/^\/api/, '')
      }
    }
  },
  css: {
    preprocessorOptions: {
      scss: {
        // Vite 5 默认用 Sass 的 legacy JS API，而 sass 1.109 会对它狂刷
        //   Deprecation Warning [legacy-js-api]: The legacy JS API is deprecated ...
        // 刷屏会把 `VITE v5.x ready in ...` 和 Local/Network 地址挤出终端可视区，
        // 让人以为 dev server 没起来。切到 modern API 即可彻底静音（无需额外依赖）。
        api: 'modern'
      }
    }
  },
  build: {
    outDir: 'dist',
    chunkSizeWarningLimit: 1800
  }
})
