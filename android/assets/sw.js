/* 掌勺 · 离线缓存：第一次打开后，断网也能继续看 */
const CACHE = 'zhuoshao-v4';
const ASSETS = [
  './',
  './index.html',
  './assets/hongshaorou.jpg',
  './assets/hsr-1.jpg',
  './assets/hsr-2.jpg',
  './assets/hsr-3.jpg',
  './assets/hsr-4.jpg',
  './assets/hsr-5.jpg',
  './assets/hsr-6.jpg',
  './assets/fanqie.jpg',
  './assets/tudousi.jpg',
  './assets/kelejichi.jpg',
  './assets/luyu.jpg',
  './assets/xilanhua.jpg',
  './assets/pidanzhou.jpg',
  './assets/huanggua.jpg',
  './assets/paigutang.jpg',
  './assets/mapodoufu.jpg',
  './assets/fq-1.jpg',
  './assets/fq-2.jpg',
  './assets/fq-3.jpg',
  './assets/fq-4.jpg',
  './assets/fq-5.jpg',
  './assets/kj-1.jpg',
  './assets/kj-2.jpg',
  './assets/kj-3.jpg',
  './assets/kj-4.jpg',
  './assets/kj-5.jpg',
  './icon-192.png',
  './icon-512.png'
];

self.addEventListener('install', e => {
  e.waitUntil(
    caches.open(CACHE)
      .then(c => Promise.all(ASSETS.map(u => c.add(u).catch(() => null))))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', e => {
  e.waitUntil(
    caches.keys()
      .then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', e => {
  const req = e.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  if (url.origin !== location.origin) return;

  if (req.mode === 'navigate') {
    e.respondWith(
      fetch(req)
        .then(res => {
          const copy = res.clone();
          caches.open(CACHE).then(c => c.put('./index.html', copy));
          return res;
        })
        .catch(() => caches.match('./index.html').then(hit => hit || caches.match('./')))
    );
    return;
  }

  e.respondWith(
    caches.match(req).then(hit => {
      if (hit) return hit;
      return fetch(req).then(res => {
        if (res && res.status === 200) {
          const copy = res.clone();
          caches.open(CACHE).then(c => c.put(req, copy));
        }
        return res;
      }).catch(() => hit);
    })
  );
});