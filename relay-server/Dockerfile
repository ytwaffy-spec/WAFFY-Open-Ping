FROM node:20-alpine
WORKDIR /app
COPY package.json openping_relay.js ./
ENV OPENPING_HOST=0.0.0.0
ENV OPENPING_PORT=19201
EXPOSE 19201/udp
CMD ["node", "openping_relay.js"]
