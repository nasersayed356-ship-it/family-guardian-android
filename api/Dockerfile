FROM node:22-alpine
WORKDIR /app
COPY package.json ./
RUN npm install --omit=dev --no-audit --no-fund
COPY --chown=node:node src ./src
USER node
EXPOSE 4000
CMD ["node","src/server.js"]
