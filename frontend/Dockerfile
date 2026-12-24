# ---- Build stage: Node compiles TypeScript + React into static files ----
    FROM node:26-alpine AS build
    WORKDIR /app
    
    COPY package.json package-lock.json ./
    RUN npm ci
    
    COPY . .
    RUN npm run build
    
    # ---- Runtime stage: nginx serves the files; Node is not in the final image ----
    FROM nginx:alpine
    COPY nginx.conf /etc/nginx/conf.d/default.conf
    COPY --from=build /app/dist /usr/share/nginx/html
    
    EXPOSE 80