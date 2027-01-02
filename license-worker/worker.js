// FileBox Auto Backup: licence check, for a Cloudflare Worker.
// Needs a KV namespace bound as LICENSES and a secret named ADMIN_KEY.
// App:   POST /            {"email","phone","model"}        -> {"status":"ok|unknown|full|blocked"}
// Owner: POST /admin/add   {"email","phones":1}  header x-admin-key
//        POST /admin/block {"email"}             header x-admin-key
//        POST /admin/reset {"email"}             header x-admin-key   (forgets its phones)
const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { 'content-type': 'application/json' } });

export default {
  async fetch(req, env) {
    if (req.method !== 'POST') return json({ status: 'error' }, 405);
    let b;
    try { b = await req.json(); } catch { return json({ status: 'error' }, 400); }
    const email = String(b.email || '').trim().toLowerCase();
    if (!/^[^@\s]{1,64}@[^@\s]{1,190}$/.test(email)) return json({ status: 'unknown' });
    const path = new URL(req.url).pathname;
    const lic = await env.LICENSES.get(email, 'json');

    if (path.startsWith('/admin/')) {
      if (!env.ADMIN_KEY || req.headers.get('x-admin-key') !== env.ADMIN_KEY) return json({ status: 'denied' }, 403);
      if (path === '/admin/add') {
        await env.LICENSES.put(email, JSON.stringify({ max: Number(b.phones) || 1, phones: lic?.phones || [], blocked: false }));
      } else if (!lic) {
        return json({ status: 'unknown' });
      } else if (path === '/admin/block') {
        await env.LICENSES.put(email, JSON.stringify({ ...lic, blocked: true }));
      } else if (path === '/admin/reset') {
        await env.LICENSES.put(email, JSON.stringify({ ...lic, phones: [] }));
      } else return json({ status: 'error' }, 404);
      return json({ status: 'ok' });
    }

    if (!lic) return json({ status: 'unknown' });
    if (lic.blocked) return json({ status: 'blocked' });
    const phone = String(b.phone || '').slice(0, 64);
    if (!phone) return json({ status: 'error' }, 400);
    if (!lic.phones.some((p) => p.id === phone)) {
      if (lic.phones.length >= lic.max) return json({ status: 'full' });
      lic.phones.push({ id: phone, model: String(b.model || '').slice(0, 60), at: new Date().toISOString() });
      await env.LICENSES.put(email, JSON.stringify(lic));
    }
    return json({ status: 'ok' });
  },
};
