FROM mcr.microsoft.com/playwright:v1.56.1-noble
WORKDIR /srv/runner
COPY package.json ./
RUN npm install --omit=dev --ignore-scripts=false
COPY server.mjs ./
ENV NODE_ENV=production PORT=8080
EXPOSE 8080
USER pwuser
CMD ["node", "server.mjs"]
