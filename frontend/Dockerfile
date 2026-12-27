# syntax=docker/dockerfile:1

# Stage 1: build the SPA
FROM node:22-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
# Gateway origin (no /api/v1) baked into the bundle at build time (Vite env vars are build-time only).
# Empty = same origin as the SPA.
ARG VITE_GATEWAY_URL=
ENV VITE_GATEWAY_URL=$VITE_GATEWAY_URL
# The Google client ID, the same as Account's. Public, so it is safe in the bundle.
ARG VITE_GOOGLE_CLIENT_ID=
ENV VITE_GOOGLE_CLIENT_ID=$VITE_GOOGLE_CLIENT_ID
RUN npm run build

# Stage 2: serve the static files with Nginx (Machine 3, DEP-U03)
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80
