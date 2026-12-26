# syntax=docker/dockerfile:1
# 前端镜像：Node 构建 -> Nginx 静态站点 + /api 反向代理（SSE 不缓冲）
FROM node:22-alpine AS build
WORKDIR /web
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /web/dist /usr/share/nginx/html
EXPOSE 80
