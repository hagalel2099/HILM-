// Self-destructing Service Worker to purge legacy "meu-avatar-escola" cache on mobile & desktop
self.addEventListener("install", () => {
  self.skipWaiting();
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    (async () => {
      try {
        const cacheKeys = await self.caches.keys();
        await Promise.all(cacheKeys.map((key) => self.caches.delete(key)));
      } catch {
        // Ignore cache cleanup errors
      }
      try {
        await self.registration.unregister();
      } catch {
        // Ignore unregister errors
      }
      try {
        const windowClients = await self.clients.matchAll({ type: "window" });
        for (const client of windowClients) {
          if ("navigate" in client && typeof client.navigate === "function") {
            client.navigate(client.url).catch(() => {});
          }
        }
      } catch {
        // Ignore client navigation errors
      }
    })(),
  );
});
