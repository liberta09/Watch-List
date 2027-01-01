// database.rules.json testleri. Çalıştırma: README.md
import { test, before, after, beforeEach, describe } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { ref, get, set, update, remove, serverTimestamp, query, orderByKey, limitToFirst } from 'firebase/database';

const ADMIN = '85lwGSAWPRXay3oSu4AQAfw2hM73';
const DAY = new Date().toISOString().slice(0, 10).replaceAll('-', '');
const ACT = `${DAY}_TV_1396`;
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-watchlist',
    database: { host: '127.0.0.1', port: 9000, rules: readFileSync(new URL('../../database.rules.json', import.meta.url), 'utf8') },
  });
});
after(() => env.cleanup());

const contexts = new Map();
const as = (uid) => {
  if (!contexts.has(uid)) {
    const context = uid === null ? env.unauthenticatedContext()
      : env.authenticatedContext(uid, { firebase: { sign_in_provider: uid === 'anon' ? 'anonymous' : 'password' } });
    contexts.set(uid, context.database());
  }
  return contexts.get(uid);
};
const at = (uid, path) => ref(as(uid), path);
const ok = assertSucceeds;
const no = assertFails;
const NOW = serverTimestamp();
const seed = (fn) => env.withSecurityRulesDisabled((c) => fn((path, value) => set(ref(c.database(), path), value)));
const peek = async (path) => { let v; await env.withSecurityRulesDisabled(async (c) => { v = (await get(ref(c.database(), path))).val(); }); return v; };

const settings = (o = {}) => ({ on: true, watched: true, ratings: true, favorites: true, ...o });
const copy = () => ({
  summary: { watched: 3, episodes: 40, average: 8.2 },
  watching: { TV_1396: { title: 'Dizi', poster: '/a.jpg', backdrop: '/b.jpg', season: 2, episode: 4, count: 8, at: 1000 } },
  titles: { TV_1396: { title: 'Dizi', poster: '/a.jpg', season: 2, episode: 4, rating: 9, favorite: true }, MOVIE_550: { title: 'Film', done: true } },
  activity: { [ACT]: { key: 'TV_1396', title: 'Dizi', at: 1000, episodes: '2x3-4', rating: 9 } },
});

// ali: sahip. bora: arkadaşı. cem: yabancı. dila: eski arkadaş. ece: ali'nin engellediği. fuat: yasaklı (ali'nin arkadaşı). gul: özelliği açmamış.
beforeEach(async () => {
  await env.clearDatabase();
  await seed(async (put) => {
    await put('/', {
      users: Object.fromEntries(['ali', 'bora', 'cem', 'dila', 'ece', 'fuat'].map((u) => [u, { myList: [{ id: 1, note: 'gizli' }], friends: { settings: settings() } }])
        .concat([['gul', { myList: [{ id: 2 }] }]])),
      usernames: { ali: 'ali', bora: 'bora', cem: 'cem', dila: 'dila', ece: 'ece', fuat: 'fuat' },
      profiles: Object.fromEntries(['ali', 'bora', 'cem', 'dila', 'ece', 'fuat'].map((u) => [u, { username: u, name: u.toUpperCase() }])),
      friends: { ali: { bora: 1, fuat: 1 }, bora: { ali: 1 }, fuat: { ali: 1 } },
      blocks: { ali: { ece: 1 } },
      bans: { fuat: 1 },
      social: { ali: copy(), bora: copy(), cem: copy() },
      likes: { ali: { [ACT]: { bora: true } } },
      reports: { cem: { bora: { reason: 'spam', at: 1, username: 'cem', by: 'bora' } } },
      devices: { d1: { online: true } },
      shared: { KOD12345: { ownerUid: 'ali', title: 'Liste', items: [{ tmdbId: 1 }] } },
    });
  });
});

const everyone = { sahip: 'ali', arkadaş: 'bora', yabancı: 'cem', 'eski arkadaş': 'dila', engellenen: 'ece', yasaklı: 'fuat', anonim: 'anon', oturumsuz: null, 'özelliği kapalı': 'gul' };
/** Her düğüm için kim okuyabilir; yazılmayan herkes reddedilmeli. */
const readers = {
  'social/ali': ['sahip', 'arkadaş', 'yasaklı'],
  'social/ali/summary': ['sahip', 'arkadaş', 'yasaklı'],
  'social/ali/titles/TV_1396': ['sahip', 'arkadaş', 'yasaklı'],
  'social/ali/activity': ['sahip', 'arkadaş', 'yasaklı'],
  'profiles/ali': ['sahip', 'arkadaş', 'yasaklı'],
  'friends/ali': ['sahip'],
  'requests/ali': ['sahip'],
  'blocks/ali': ['sahip'],
  'likes/ali': ['sahip', 'arkadaş', 'yasaklı'],
  'usernames/ali': ['sahip', 'arkadaş', 'yabancı', 'eski arkadaş', 'yasaklı', 'özelliği kapalı'],
  'reports/cem': [],
  'reports/cem/bora': [],
  'bans/fuat': [],
  'users/ali': ['sahip'],
  'users/ali/friends': ['sahip'],
};
describe('okuma: her düğüm, her rol', () => {
  for (const [path, allowed] of Object.entries(readers)) {
    for (const [role, uid] of Object.entries(everyone)) {
      const can = allowed.includes(role);
      test(`${path}: ${role} ${can ? 'okur' : 'okuyamaz'}`, () => (can ? ok : no)(get(at(uid, path))));
    }
  }
});

describe('üst düzey listeleme', () => {
  for (const node of ['', 'usernames', 'profiles', 'social', 'friends', 'requests', 'blocks', 'likes', 'users', 'reports', 'bans']) {
    for (const uid of ['ali', 'bora', 'anon']) test(`/${node} ${uid} için kapalı`, () => no(get(at(uid, node || '/'))));
  }
  test('sorguyla da listelenemez', async () => {
    for (const node of ['usernames', 'profiles', 'social']) await no(get(query(at('ali', node), orderByKey(), limitToFirst(1))));
  });
  test('yönetici bile sosyal veriyi ve adları toplu okuyamaz', async () => {
    for (const node of ['usernames', 'profiles', 'social', 'friends', 'users']) await no(get(at(ADMIN, node)));
  });
});

/** Rolün kendi adına deneyebileceği yazmalar; hepsi başkasının (ali) verisine. */
describe('yazma: başkasının verisi', () => {
  const targets = {
    'social/ali/summary/watched': 1,
    'social/ali/titles/TV_5': { title: 'X', done: true },
    'social/ali': null,
    'profiles/ali/name': 'Sahte',
    'profiles/ali': null,
    'usernames/ali': null,
    'blocks/ali/cem': NOW,
    'blocks/ali/ece': null,
    'likes/ali': null,
    'bans/ali': NOW,
    'users/ali/friends/settings/on': false,
  };
  for (const [role, uid] of Object.entries(everyone)) {
    if (uid === 'ali') continue;
    for (const [path, value] of Object.entries(targets)) test(`${role}: ${path} yazılamaz`, () => no(set(at(uid, path), value)));
  }
});

describe('özelliği açma ve kullanıcı adı', () => {
  const open = (uid, name, o = {}) => update(at(uid, '/'), {
    [`usernames/${name}`]: uid, [`profiles/${uid}`]: { username: name, name: 'Gül' }, [`users/${uid}/friends/settings`]: settings(), ...o,
  });
  test('boş ad alınır', () => ok(open('gul', 'gul_1')));
  test('yanıtı gelmeyen açma yeniden denenebilir', async () => { await ok(open('gul', 'gul_1')); await ok(open('gul', 'gul_1')); });
  test('dolu ad alınamaz', () => no(open('gul', 'ali')));
  test('ad çalınamaz: kayıt doğrudan değiştirilemez', () => no(set(at('cem', 'usernames/ali'), 'cem')));
  test('ad başkasının üstüne yazılamaz', () => no(set(at('gul', 'usernames/yeni'), 'cem')));
  test('anonim oturum ad alamaz', () => no(open('anon', 'anonim')));
  test('yasaklı hesap yeni ad alamaz', () => no(update(at('fuat', '/'), { 'usernames/fuat': null, 'usernames/fuat2': 'fuat', 'profiles/fuat/username': 'fuat2' })));
  for (const bad of ['ab', 'a'.repeat(21), 'Kaan', 'kaan!', '1kaan', '_kaan', 'çınar', 'ka an', 'ka-an']) test(`geçersiz ad: ${bad}`, () => no(open('gul', bad)));
  for (const good of ['abc', 'a'.repeat(20), 'a_1', 'kaan_07']) test(`geçerli ad: ${good}`, () => ok(open('gul', good)));
  test('ad profilsiz alınamaz (ad biriktirme)', () => no(set(at('cem', 'usernames/cem2'), 'cem')));
  test('profildeki ad usernames içinde o uid ait olmalı', async () => {
    await no(set(at('cem', 'profiles/cem/username'), 'ali'));
    await no(set(at('cem', 'profiles/cem/username'), 'bosad'));
  });
  test('ad değiştirince eskisi bırakılır', () => ok(update(at('cem', '/'), { 'usernames/cem': null, 'usernames/cem2': 'cem', 'profiles/cem/username': 'cem2' })));
  test('eskisi bırakılmadan ad değiştirilemez', () => no(update(at('cem', '/'), { 'usernames/cem2': 'cem', 'profiles/cem/username': 'cem2' })));
  test('profil dururken ad bırakılamaz', () => no(remove(at('cem', 'usernames/cem'))));
  test('bırakılan adı başkası alabilir', async () => {
    await ok(update(at('cem', '/'), { 'usernames/cem': null, 'profiles/cem': null }));
    await ok(open('gul', 'cem'));
  });
  test('görünen ada e-posta yazılamaz', () => no(set(at('cem', 'profiles/cem/name'), 'cem@example.com')));
  test('görünen ad uzunluğu', async () => {
    await ok(set(at('cem', 'profiles/cem/name'), 'a'.repeat(40)));
    await no(set(at('cem', 'profiles/cem/name'), 'a'.repeat(41)));
    await no(set(at('cem', 'profiles/cem/name'), ''));
    await no(set(at('cem', 'profiles/cem/name'), 5));
  });
  test('profilde bilinmeyen alan', () => no(set(at('cem', 'profiles/cem/email'), 'x')));
});

describe('istek', () => {
  const send = (me, from, to, v = NOW) => set(at(me, `requests/${to}/${from}`), v);
  test('yabancı istek gönderir, alan ve gönderen görür, adlar açılır', async () => {
    await no(get(at('ali', 'profiles/cem')));
    await ok(send('cem', 'cem', 'ali'));
    await ok(get(at('ali', 'requests/ali')));
    await ok(get(at('cem', 'requests/ali/cem')));
    await ok(get(at('ali', 'profiles/cem')));
    await ok(get(at('cem', 'profiles/ali')));
    await no(get(at('cem', 'social/ali')));
  });
  test('başkasının adına gönderilemez', async () => { await no(send('cem', 'dila', 'ali')); await no(send('ali', 'cem', 'ali')); });
  test('kendine gönderilemez', () => no(send('cem', 'cem', 'cem')));
  test('arkadaşına gönderilemez', () => no(send('bora', 'bora', 'ali')));
  test('kendisini engelleyene gönderemez', () => no(send('ece', 'ece', 'ali')));
  test('engellediğine gönderemez', () => no(send('ali', 'ali', 'ece')));
  test('yasaklı gönderemez', () => no(send('fuat', 'fuat', 'cem')));
  test('anonim gönderemez', () => no(send('anon', 'anon', 'ali')));
  test('özelliği kapalı olan gönderemez ve alamaz', async () => { await no(send('gul', 'gul', 'ali')); await no(send('cem', 'cem', 'gul')); });
  test('zaman sunucunun zamanı olmalı', async () => { await no(send('cem', 'cem', 'ali', 5)); await no(send('cem', 'cem', 'ali', 'x')); await no(send('cem', 'cem', 'ali', { a: 1 })); });
  test('ikinci kez yazılamaz', async () => { await ok(send('cem', 'cem', 'ali')); await no(send('cem', 'cem', 'ali')); });
  test('karşıdan istek varken yenisi yazılmaz', async () => { await ok(send('cem', 'cem', 'ali')); await no(send('ali', 'ali', 'cem')); });
  test('gönderen geri çeker, alan reddeder, üçüncü kişi silemez', async () => {
    await ok(send('cem', 'cem', 'ali'));
    await no(remove(at('bora', 'requests/ali/cem')));
    await ok(remove(at('cem', 'requests/ali/cem')));
    await ok(send('cem', 'cem', 'ali'));
    await ok(remove(at('ali', 'requests/ali/cem')));
  });
});

describe('arkadaşlık', () => {
  /** [me], [from] kişisinden gelen isteği kabul eder. */
  const accept = (me, from) => update(at(me, '/'), { [`friends/${me}/${from}`]: NOW, [`friends/${from}/${me}`]: NOW, [`requests/${me}/${from}`]: null, [`requests/${from}/${me}`]: null });
  const request = (from, to) => set(at(from, `requests/${to}/${from}`), NOW);
  test('alan kabul eder; iki taraf birbirini okur', async () => {
    await request('cem', 'ali');
    await ok(accept('ali', 'cem'));
    await ok(get(at('cem', 'social/ali')));
    await ok(get(at('ali', 'social/cem')));
  });
  test('sahte arkadaşlık: istek olmadan kurulamaz', async () => {
    await no(accept('cem', 'ali'));
    await no(set(at('cem', 'friends/ali/cem'), NOW));
    await no(set(at('cem', 'friends/cem/ali'), NOW));
  });
  test('sahte arkadaşlık: gönderen kendi isteğini kabul edemez', async () => {
    await request('cem', 'ali');
    await no(accept('cem', 'ali'));
    await no(update(at('cem', '/'), { 'friends/ali/cem': NOW, 'friends/cem/ali': NOW, 'requests/ali/cem': null }));
  });
  test('sahte arkadaşlık: istek ve kabul aynı yazmada yapılamaz', () =>
    no(update(at('cem', '/'), { 'requests/cem/ali': NOW, 'friends/ali/cem': NOW, 'friends/cem/ali': NOW })));
  test('tek yönlü kabul olmaz', async () => {
    await request('cem', 'ali');
    await no(update(at('ali', '/'), { 'friends/ali/cem': NOW, 'requests/ali/cem': null }));
  });
  test('istek silinmeden kabul olmaz (sonradan yeniden arkadaş yapılamasın)', async () => {
    await request('cem', 'ali');
    await no(update(at('ali', '/'), { 'friends/ali/cem': NOW, 'friends/cem/ali': NOW }));
  });
  test('iki taraf da siler, okuma anında kapanır', async () => {
    for (const me of ['ali', 'bora']) {
      await seed((put) => put('friends', { ali: { bora: 1 }, bora: { ali: 1 } }));
      await ok(get(at('bora', 'social/ali')));
      await ok(update(at(me, '/'), { 'friends/ali/bora': null, 'friends/bora/ali': null }));
      await no(get(at('bora', 'social/ali')));
      await no(get(at('ali', 'social/bora')));
      await no(get(at('bora', 'profiles/ali')));
      await no(get(at('bora', 'likes/ali')));
    }
  });
  test('tek yönü silinip okumaya devam edilemez', () => no(remove(at('ali', 'friends/ali/bora'))));
  test('üçüncü kişi silemez', () => no(update(at('cem', '/'), { 'friends/ali/bora': null, 'friends/bora/ali': null })));
  test('yasaklı kabul edemez', async () => { await request('cem', 'fuat'); await no(accept('fuat', 'cem')); });
  test('zaman ve tür doğrulanır', async () => {
    await request('cem', 'ali');
    await no(update(at('ali', '/'), { 'friends/ali/cem': 'x', 'friends/cem/ali': NOW, 'requests/ali/cem': null }));
  });
});

describe('engelleme', () => {
  const block = (me, other, extra = {}) => update(at(me, '/'), {
    [`blocks/${me}/${other}`]: NOW, [`friends/${me}/${other}`]: null, [`friends/${other}/${me}`]: null, [`requests/${me}/${other}`]: null, [`requests/${other}/${me}`]: null, ...extra,
  });
  test('engellenen arkadaş hemen okuyamaz ve bulamaz', async () => {
    await ok(block('ali', 'bora'));
    for (const path of ['social/ali', 'social/ali/summary', 'likes/ali', 'profiles/ali', 'usernames/ali', 'blocks/ali']) await no(get(at('bora', path)));
    await no(set(at('bora', 'requests/ali/bora'), NOW));
  });
  test('arkadaşlık durduğu halde engel yazılamaz', () => no(set(at('ali', 'blocks/ali/bora'), NOW)));
  test('arkadaşlık kaydı kalsa bile engellenen okuyamaz', async () => {
    await seed((put) => put('blocks/ali/bora', 1));
    await no(get(at('bora', 'social/ali')));
    await no(get(at('bora', 'likes/ali')));
  });
  test('engellenen engeli kaldıramaz, sahibi kaldırır', async () => {
    await no(remove(at('ece', 'blocks/ali/ece')));
    await ok(remove(at('ali', 'blocks/ali/ece')));
    await ok(set(at('ece', 'requests/ali/ece'), NOW));
  });
  test('kendini engelleyemez, yanlış tür yazılamaz', async () => { await no(set(at('ali', 'blocks/ali/ali'), NOW)); await no(set(at('ali', 'blocks/ali/cem'), true)); });
});

describe('kopya: sahibinin yazması ve doğrulama', () => {
  const put = (path, value, uid = 'ali') => set(at(uid, `social/${uid}/${path}`), value);
  const t = (o) => ({ title: 'X', ...o });
  const act = (o) => ({ key: 'TV_5', title: 'X', at: NOW, ...o });
  const id = `${DAY}_TV_5`;
  test('sahibi bütün bölümleri yazar', async () => {
    await ok(set(at('ali', 'social/ali'), copy()));
    await ok(put('titles/TV_5', t({ season: 1, episode: 2, rating: 7, favorite: true })));
    await ok(put(`activity/${id}`, act({ episodes: '1x1-3,1x5,2x1', started: true, season: 1, rating: 10, favorite: true })));
  });
  test('özelliği açmayan, kapatan ve anonim yazamaz', async () => {
    await no(put('titles/TV_5', t({ rating: 7 }), 'gul'));
    await no(put('titles/TV_5', t({ rating: 7 }), 'anon'));
    await seed((p) => p('users/ali/friends/settings/on', null));
    await no(put('titles/TV_5', t({ rating: 7 })));
    await ok(remove(at('ali', 'social/ali')));
  });
  const off = (key) => seed((p) => p(`users/ali/friends/settings/${key}`, false));
  test('İzlediklerim kapalıyken izleme bilgisi yazılamaz', async () => {
    await off('watched');
    await no(put('titles/TV_5', t({ season: 1, episode: 2 })));
    await no(put('titles/MOVIE_5', t({ done: true })));
    await no(put('watching/TV_5', { title: 'X', season: 1, episode: 1, at: NOW }));
    await no(put('summary/watched', 4));
    await no(put('summary/episodes', 4));
    for (const o of [{ episodes: '1x1' }, { started: true }, { season: 1 }, { done: true }]) await no(put(`activity/${id}`, act(o)));
    await ok(put('titles/TV_5', t({ rating: 8 })));
  });
  test('Puanlarım kapalıyken puan yazılamaz', async () => {
    await off('ratings');
    await no(put('titles/TV_5', t({ rating: 8 })));
    await no(put('summary/average', 8));
    await no(put(`activity/${id}`, act({ rating: 8 })));
    await ok(put('titles/TV_5', t({ season: 1, episode: 2 })));
  });
  test('Favorilerim kapalıyken favori yazılamaz', async () => {
    await off('favorites');
    await no(put('titles/TV_5', t({ favorite: true })));
    await no(put(`activity/${id}`, act({ favorite: true })));
  });
  test('kapatma ve silme tek yazmada', () => ok(update(at('ali', '/'), {
    'users/ali/friends/settings/ratings': false, 'social/ali/titles': { TV_1396: { title: 'Dizi', season: 2, episode: 4 } },
    'social/ali/summary/average': null, [`social/ali/activity/${ACT}/rating`]: null,
  })));
  test('gizlenen yapım hiçbir bölüme yazılamaz', async () => {
    await seed((p) => p('users/ali/friends/hidden/TV_5', { title: 'X' }));
    await no(put('titles/TV_5', t({ rating: 8 })));
    await no(put('watching/TV_5', { title: 'X', season: 1, episode: 1, at: NOW }));
    await no(put(`activity/${id}`, act({ rating: 8 })));
    await ok(put('titles/TV_6', t({ rating: 8 })));
  });
  test('not, e-posta ve bilinmeyen alanlar reddedilir', async () => {
    await no(put('notes', 'x'));
    await no(put('email', 'x'));
    await no(put('titles/TV_5', t({ rating: 8, note: 'x' })));
    await no(put('watching/TV_5', { title: 'X', season: 1, episode: 1, at: NOW, note: 'x' }));
    await no(put('summary/note', 'x'));
    await no(put(`activity/${id}`, act({ rating: 8, text: 'x' })));
  });
  const badTitles = {
    'ad yok': { rating: 5 }, 'ad uzun': t({ rating: 5, title: 'a'.repeat(201) }), 'ad sayı': t({ rating: 5, title: 5 }), 'ad boş': t({ rating: 5, title: '' }),
    'paylaşılacak bilgi yok': t({}), 'puan 0': t({ rating: 0 }), 'puan 11': t({ rating: 11 }), 'puan 7.5': t({ rating: 7.5 }), 'puan yazı': t({ rating: '8' }),
    'bölümsüz sezon': t({ season: 1 }), 'sezonsuz bölüm': t({ episode: 1 }), 'sezon 1000': t({ season: 1000, episode: 1 }), 'favori false': t({ favorite: false }),
    'afiş adresi': t({ rating: 5, poster: 'https://x.y/a.jpg' }), 'afiş uzun': t({ rating: 5, poster: '/' + 'a'.repeat(101) }), 'afiş html': t({ rating: 5, poster: '/"><script>' }),
  };
  for (const [name, value] of Object.entries(badTitles)) test(`titles: ${name}`, () => no(put('titles/TV_5', value)));
  for (const key of ['TV_x', 'tv_5', 'TV_', 'BOOK_5', 'TV_1234567890']) test(`titles anahtarı: ${key}`, () => no(put(`titles/${key}`, t({ rating: 5 }))));
  const w = (o) => ({ title: 'X', season: 1, episode: 1, at: NOW, ...o });
  test('watching doğrulaması', async () => {
    await ok(put('watching/TV_5', w({ count: 10, done: true, poster: '/a.jpg', backdrop: '/b.png' })));
    await no(put('watching/MOVIE_5', w({})));
    for (const bad of [{ season: 0 }, { episode: 0 }, { episode: 1.5 }, { count: 0 }, { count: 'x' }, { at: Date.now() + 3600_000 }, { at: 'x' }, { title: 'a'.repeat(201) }, { backdrop: 'x' }, { done: 1 }]) await no(put('watching/TV_5', w(bad)));
  });
  test('summary doğrulaması', async () => {
    for (const bad of [{ watched: -1 }, { watched: 1.5 }, { watched: '5' }, { episodes: 2_000_000 }, { average: 11 }, { average: 'x' }]) await no(put('summary', bad));
    await ok(put('summary', { watched: 0, episodes: 0, average: 7.25 }));
  });
  test('activity doğrulaması', async () => {
    await no(put(`activity/${DAY}_TV_6`, act({ rating: 5 })));
    await no(put('activity/rastgele', act({ rating: 5 })));
    await no(put(`activity/${id}`, act({})));
    for (const bad of [{ episodes: '1x' }, { episodes: 'S1_E1' }, { episodes: '1x1,'.repeat(100) + '1x1' }, { episodes: true }, { at: Date.now() + 86400_000, rating: 5 }, { season: 'x' }, { started: false, rating: 5 }, { title: 'a'.repeat(201), rating: 5 }]) await no(put(`activity/${id}`, act(bad)));
  });
  test('kayıt yerine düz değer yazılamaz', async () => { await no(put('titles/TV_5', 'x')); await no(put('titles', 'x')); await no(put('activity', true)); await no(set(at('ali', 'social/ali'), 'x')); });
});

describe('beğeni', () => {
  const like = (me, liker, id = ACT, v = true) => set(at(me, `likes/ali/${id}/${liker}`), v);
  test('arkadaş beğenir ve geri alır', async () => { await ok(like('bora', 'bora')); await ok(remove(at('bora', `likes/ali/${ACT}/bora`))); });
  test('başkası adına beğenilemez', () => no(like('bora', 'cem')));
  for (const uid of ['cem', 'dila', 'ece', 'fuat', 'anon', 'ali', 'gul']) test(`${uid} beğenemez`, () => no(like(uid, uid)));
  test('olmayan hareket beğenilemez', () => no(like('bora', 'bora', `${DAY}_TV_999`)));
  test('yalnız true yazılır', async () => { await no(like('bora', 'bora', ACT, 1)); await no(like('bora', 'bora', ACT, 'x')); await no(like('bora', 'bora', ACT, { a: true })); });
  test('eski arkadaş beğenisini silebilir, başkasınınkini silemez', async () => {
    await seed((p) => p('friends', null));
    await no(remove(at('cem', `likes/ali/${ACT}/bora`)));
    await ok(remove(at('bora', `likes/ali/${ACT}/bora`)));
  });
  test('sahibi hareketle birlikte beğenileri siler', async () => { await ok(remove(at('ali', `likes/ali/${ACT}`))); await ok(remove(at('ali', 'likes/ali'))); });
});

describe('şikâyet ve yasak', () => {
  const report = (me, target, o = {}) => set(at(me, `reports/${target}/${me}`), { reason: 'abuse', at: NOW, username: target, by: me, ...o });
  test('yazılır ama yazan okuyamaz; yönetici okur ve kapatır', async () => {
    await ok(report('bora', 'ali'));
    await no(get(at('bora', 'reports/ali/bora')));
    await no(get(at('ali', 'reports/ali')));
    await ok(get(at(ADMIN, 'reports')));
    await ok(get(at(ADMIN, 'profiles/ali')));
    await ok(remove(at(ADMIN, 'reports/ali')));
  });
  test('başkası adına, kendine, anonim ve yasaklı yazamaz', async () => {
    await no(set(at('bora', 'reports/ali/cem'), { reason: 'spam', at: NOW, username: 'ali', by: 'cem' }));
    await no(report('ali', 'ali'));
    await no(report('anon', 'ali'));
    await no(report('fuat', 'ali'));
  });
  test('alanlar doğrulanır', async () => {
    for (const bad of [{ reason: 'serbest yazı' }, { reason: null }, { at: 5 }, { username: 'cem' }, { by: 'cem' }, { note: 'x' }]) await no(report('bora', 'ali', bad));
  });
  test('edilen kendi hakkındaki şikâyeti silemez, eden siler', async () => {
    await no(remove(at('cem', 'reports/cem/bora')));
    await no(remove(at('cem', 'reports/cem')));
    await ok(remove(at('bora', 'reports/cem/bora')));
  });
  test('yasağı yalnız yönetici yazar ve kaldırır', async () => {
    await no(remove(at('fuat', 'bans/fuat')));
    await ok(get(at(ADMIN, 'bans')));
    await ok(set(at(ADMIN, 'bans/cem'), NOW));
    await ok(remove(at(ADMIN, 'bans/fuat')));
    await no(set(at(ADMIN, 'bans/cem'), { x: 1 }));
  });
});

describe('kapatma ve hesap silme', () => {
  const wipe = (me, friends, name = me) => update(at(me, '/'), {
    [`usernames/${name}`]: null, [`profiles/${me}`]: null, [`social/${me}`]: null, [`likes/${me}`]: null, [`blocks/${me}`]: null, [`users/${me}/friends`]: null,
    ...Object.fromEntries(friends.flatMap((f) => [[`friends/${me}/${f}`, null], [`friends/${f}/${me}`, null]])),
  });
  test('tek yazmada hepsi gider', async () => {
    await ok(set(at('cem', 'requests/ali/cem'), NOW));
    await ok(update(at('ali', '/'), { 'requests/ali/cem': null }));
    await ok(wipe('ali', ['bora', 'fuat']));
    const all = { ...(await peek('/')) };
    delete all.shared; delete all.users;
    if (JSON.stringify(all).includes('"ali"')) throw new Error('iz kaldı: ' + JSON.stringify(all));
  });
  test('yasaklı hesap da verisini silebilir', () => ok(wipe('fuat', ['ali'])));
  test('users silinirse (eski sürümden hesap silme) kalan kopya ve profil kimseye görünmez', async () => {
    await ok(remove(at('ali', 'users/ali')));
    for (const path of ['social/ali', 'profiles/ali', 'likes/ali']) await no(get(at('bora', path)));
    await ok(update(at('bora', '/'), { 'friends/ali/bora': null, 'friends/bora/ali': null }));
  });
});

describe('1.2.3 davranışı bozulmadı', () => {
  test('users: yalnız sahibi, anonim de kendi uid altında', async () => {
    await ok(set(at('ali', 'users/ali/myList'), [{ id: 1 }]));
    await ok(set(at('ali', 'users/ali/sharedCodes/KOD'), true));
    await no(get(at('bora', 'users/ali/myList')));
    await no(get(at('bora', 'users/ali/notes')));
    await no(set(at('bora', 'users/ali/myList'), []));
    await ok(set(at('anon', 'users/anon/x'), 1));
    await no(get(at(ADMIN, 'users/ali')));
    await ok(remove(at('ali', 'users/ali')));
  });
  test('devices: her oturum yazar, yalnız yönetici okur', async () => {
    await ok(set(at('anon', 'devices/d2'), { online: true, lastSeen: NOW }));
    await no(set(at(null, 'devices/d2'), { online: true }));
    await no(get(at('ali', 'devices')));
    await ok(get(at(ADMIN, 'devices')));
  });
  test('history: bir kez yazılır', async () => {
    await ok(set(at('anon', 'history/d1/e1'), { event: 'login', timestamp: NOW }));
    await no(set(at('anon', 'history/d1/e1'), { event: 'login', timestamp: NOW }));
    await no(set(at('anon', 'history/d1/e2'), { event: 'login' }));
    await no(get(at('ali', 'history')));
    await ok(get(at(ADMIN, 'history')));
  });
  test('commands: yönetici yazar, cihaz işaretler', async () => {
    await no(set(at('ali', 'commands/d1'), { action: 'x' }));
    await ok(set(at(ADMIN, 'commands/d1'), { action: 'x', executed: false }));
    await ok(get(at('anon', 'commands/d1')));
    await ok(set(at('anon', 'commands/d1/executed'), true));
  });
  test('shared: kodu bilen okur, yalnız sahibi değiştirir', async () => {
    await ok(get(at(null, 'shared/KOD12345')));
    await no(get(at('ali', 'shared')));
    await ok(set(at('bora', 'shared/YENI2345'), { ownerUid: 'bora', title: 'L', items: [{ tmdbId: 1 }] }));
    await no(set(at('bora', 'shared/YENI2346'), { ownerUid: 'ali', title: 'L', items: [{ tmdbId: 1 }] }));
    await no(set(at('bora', 'shared/KOD12345'), { ownerUid: 'bora', title: 'L', items: [{ tmdbId: 1 }] }));
    await no(remove(at('bora', 'shared/KOD12345')));
    await ok(remove(at('ali', 'shared/KOD12345')));
  });
});
