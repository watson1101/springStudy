# ms-frontend 多阶段构建：Vue3 + Vite -> nginx 静态托管
#
# 融合说明：原 Dockerfile 位于 microservice-learn/frontend/，路径均带 frontend/ 前缀
# （构建上下文为 microservice-learn 项目根）。迁入 ss-vue 后改为「以 ss-vue 自身为构建上下文」，
# 因此去掉 frontend/ 前缀，docker build 时需 cd 到 ss-vue 目录执行。
#
# 另外：ss-vue 脚手架使用 Vite 8，要求 Node >= 22.18，故基础镜像由 node:20-alpine 升级为 node:22-alpine。
# Stage 1: 构建 Vite 产物
FROM node:22-alpine AS build
WORKDIR /app
# 先复制 package + lock，最大化 layer 缓存
COPY package*.json ./
# 锁版本、使用淘宝源加速服务器内网构建
RUN npm ci --registry=https://registry.npmmirror.com || npm install --registry=https://registry.npmmirror.com
# 复制 ss-vue 全部源码（.dockerignore 已排除 node_modules / dist）
COPY . ./
# Vite 构建产物输出到 dist/
RUN npm run build

# Stage 2: 托管静态页面 + /api 反代 ms-gateway
FROM nginx:1.27-alpine
# nginx alpine 自带 uid=101/gid=101 的 nginx 用户，与 K8s Deployment runAsUser=101 对齐
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/nginx.conf
# 让 nginx 非 root 能绑定 80 端口 & 写 cache/tmp 目录
RUN chown -R 101:101 /usr/share/nginx/html /var/cache/nginx /var/run /etc/nginx \
 && chmod -R 755 /usr/share/nginx/html
USER 101
EXPOSE 80
STOPSIGNAL SIGQUIT
CMD ["nginx", "-g", "daemon off;"]
