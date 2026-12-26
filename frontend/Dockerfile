# syntax=docker/dockerfile:1
# Kosh frontend image: nginx serving the static files that `npm run build` already produced in dist/.
#   cd frontend && npm run build      (or scripts/build.ps1)
#   docker build -t kosh-frontend .
# Built on the host for the same reason as the backend (slow downloads inside containers on this machine); see
# backend/Dockerfile. Node never ships either way: only the static files and nginx.
#
# The "unprivileged" variant from NGINX's own publisher runs as a non-root user and listens on 8080 (not 80, which
# needs root). Production would pin an exact version or digest; a moving tag keeps this demo patched.
FROM nginxinc/nginx-unprivileged:stable-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY dist/ /usr/share/nginx/html/
EXPOSE 8080
