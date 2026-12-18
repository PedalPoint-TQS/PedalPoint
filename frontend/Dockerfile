# Build the static app with Node, serve it with Nginx (which also proxies /api to the backend).
FROM node:26-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:1.30-alpine
# patched OS packages: the base image can be behind the security updates of Alpine (Trivy scan in CI, PDP-56)
RUN apk upgrade --no-cache && apk add --no-cache "busybox>=1.37.0-r35" "ssl_client>=1.37.0-r35"
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
