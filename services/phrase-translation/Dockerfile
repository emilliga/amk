FROM node:24-bookworm-slim
WORKDIR /app
COPY package.json pnpm-lock.yaml ./
RUN npm install --global pnpm@11.25.0 && pnpm install --prod --frozen-lockfile
COPY server.mjs webhooks.mjs family.mjs session.mjs entitlements.mjs providers.mjs quota.mjs trials.mjs apple-download.mjs AppleRootCA-G3.cer ./
# The entitlement webhook service runs the same image with: node webhooks.mjs
USER node
CMD ["node", "server.mjs"]
