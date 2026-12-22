'use strict';
// Cache only the public application shell. Drop sessions and user files never enter this cache.
const prefix='diskgram-web-shell-';
const cacheName=prefix+'6.5.0';
const resources=['web.html','library.js','web.css','web.js','web.webmanifest','assets/icon-32.png',
  'assets/icon-64.png','assets/icon-192.png','assets/diskgram.svg'].map(p=>new URL(p,self.location.href).href);
self.addEventListener('install',event=>{
  event.waitUntil(caches.open(cacheName).then(cache=>cache.addAll(resources.map(url=>new Request(url,{cache:'reload'})))));
});
self.addEventListener('activate',event=>{
  event.waitUntil((async()=>{
    for(const key of await caches.keys()){
      if(key.startsWith(prefix)&&key!==cacheName)await caches.delete(key);
    }
    await self.clients.claim();
  })());
});
self.addEventListener('fetch',event=>{
  if(event.request.method!=='GET'||!resources.includes(event.request.url))return;
  event.respondWith(caches.open(cacheName).then(async cache=>
    (await cache.match(event.request))||fetch(event.request)));
});
