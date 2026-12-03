FROM node:22-alpine
WORKDIR /app
COPY package.json ./
RUN npm install --omit=dev --no-audit --no-fund
COPY --chown=node:node src ./src
COPY --chown=node:node sql ./sql
USER node
EXPOSE 10000
CMD ["node","src/server.js"]
