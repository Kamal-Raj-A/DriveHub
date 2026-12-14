FROM --platform=$BUILDPLATFORM node:22-alpine@sha256:2dcba0c1231f6aeb65339ab6c76a46f4c1e5f697de5a48243abdcbf50edbc498 AS build
RUN apk upgrade --no-cache
WORKDIR /build
COPY package*.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

FROM alpine:3.24@sha256:f59abe656b692d901e184be3445e084786602108599d2a51d229c0f5a48c71bf
RUN apk upgrade --no-cache && apk add --no-cache 'nginx>=1.30.9-r0'
COPY nginx.conf /etc/nginx/nginx.conf
COPY site.conf /etc/nginx/site.conf
COPY --from=build /build/dist /usr/share/nginx/html
USER nginx
EXPOSE 8080
STOPSIGNAL SIGQUIT
CMD ["nginx", "-g", "daemon off;"]
HEALTHCHECK --interval=10s --timeout=4s --retries=6 CMD wget -q -O /dev/null http://127.0.0.1:8080/api/v1/health || exit 1
