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

// --- Arkadaşınla seç ---

const R1 = 'r' + '1'.repeat(20);
const R2 = 'r' + '2'.repeat(20);
const PAIR = 'together/ali/bora';
const card = (order, o = {}) => ({ title: `Yapım ${order}`, poster: '/a.jpg', year: 2020, minutes: 100, order, ...o });
const deck = () => ({ TV_1396: card(0), MOVIE_550: card(1), MOVIE_551: card(2) });
const round = (by, o = {}, d = deck()) => ({ round: { id: R1, by, at: NOW, size: 3, ...o }, deck: d });
const running = (o = {}) => seed((put) => put(PAIR, { round: { id: R1, by: 'ali', at: 1000, size: 3 }, deck: deck(), ...o }));
const voted = (ali = {}, bora = {}) => running({ votes: { [R1]: { ali, bora } }, seen: { [R1]: { ali: 1, bora: 1 } } });
const sql = (path) => `${PAIR}/${path}`;

describe('birlikte: okuma', () => {
  beforeEach(() => running({ votes: { [R1]: { ali: { TV_1396: true }, bora: { TV_1396: true, MOVIE_550: false } } }, seen: { [R1]: { ali: 1, bora: 2 } }, matches: { [R1]: { TV_1396: 1 } } }));
  for (const path of ['round', 'round/id', 'deck', 'deck/TV_1396', `seen/${R1}`, `matches/${R1}`]) {
    for (const [role, uid] of Object.entries(everyone)) {
      const can = uid === 'ali' || uid === 'bora';
      test(`${path}: ${role} ${can ? 'okur' : 'okuyamaz'}`, () => (can ? ok : no)(get(at(uid, sql(path)))));
    }
  }
  for (const [path, why] of [['', 'düğümün tamamı'], ['votes', 'bütün cevaplar'], [`votes/${R1}`, 'turun cevapları'], [`votes/${R1}/bora`, 'karşının cevapları'],
    [`votes/${R1}/bora/TV_1396`, 'karşının tek cevabı'], [`votes/${R1}/bora/MOVIE_550`, 'karşının "Olmaz" cevabı'], [`votes/${R1}/bora/MOVIE_551`, 'karşının vermediği cevap'],
    ['seen', 'bütün sayaçlar'], ['matches', 'bütün eşleşmeler']]) {
    for (const uid of ['ali', 'cem', 'fuat', 'anon', null, ADMIN]) test(`${why} okunamaz: ${uid}`, () => no(get(at(uid, path ? sql(path) : PAIR))));
  }
  test('sorguyla da karşının cevabı okunamaz', async () => {
    for (const path of ['', `/votes`, `/votes/${R1}`, `/votes/${R1}/bora`]) await no(get(query(at('ali', PAIR + path), orderByKey(), limitToFirst(1))));
  });
  test('kendi cevapları okunur', async () => { await ok(get(at('ali', sql(`votes/${R1}/ali`)))); await ok(get(at('bora', sql(`votes/${R1}/bora`)))); });
  test('üst düzeyler listelenemez', async () => { for (const uid of ['ali', 'bora', ADMIN, 'anon']) { await no(get(at(uid, 'together'))); await no(get(at(uid, 'together/ali'))); } });
  for (const [why, path, value] of [['tek yönlü arkadaşlık', 'friends/bora/ali', null], ['öbür tek yönlü arkadaşlık', 'friends/ali/bora', null], ['ali engelledi', 'blocks/ali/bora', 1], ['bora engelledi', 'blocks/bora/ali', 1],
    ['ali yasaklı', 'bans/ali', 1], ['bora yasaklı', 'bans/bora', 1], ['ali özelliği kapattı', 'users/ali/friends/settings/on', false], ['bora özelliği kapattı', 'users/bora/friends/settings/on', false]]) {
    test(`${why}: iki taraf da okuyamaz ve yazamaz`, async () => {
      await seed((put) => put(path, value));
      for (const uid of ['ali', 'bora']) {
        for (const node of ['round', 'deck', `seen/${R1}`, `matches/${R1}`, `votes/${R1}/${uid}`]) await no(get(at(uid, sql(node))));
        await no(set(at(uid, sql(`votes/${R1}/${uid}/MOVIE_551`)), true));
        await no(set(at(uid, sql(`seen/${R1}/${uid}`)), 3));
        await no(set(at(uid, PAIR), round(uid, { id: R2, prev: R1 })));
      }
    });
  }
});

describe('birlikte: tur kurma', () => {
  test('iki taraf da kurar', async () => { await ok(set(at('ali', PAIR), round('ali'))); await ok(set(at('bora', PAIR), round('bora', { id: R2, prev: R1 }))); });
  for (const [role, uid] of Object.entries(everyone)) if (uid !== 'ali' && uid !== 'bora') test(`${role} kuramaz`, () => no(set(at(uid, PAIR), round(uid ?? 'ali'))));
  test('arkadaş olmayanla kurulamaz', () => no(set(at('ali', 'together/ali/cem'), round('ali'))));
  test('engellediği kişiyle kurulamaz', () => no(set(at('ali', 'together/ali/ece'), round('ali'))));
  test('yasaklı arkadaşla kurulamaz', () => no(set(at('ali', 'together/ali/fuat'), round('ali'))));
  test('uid sırası ters düğüm kurulamaz', () => no(set(at('ali', 'together/bora/ali'), round('ali'))));
  test('başkasının adına kurulamaz', () => no(set(at('ali', PAIR), round('bora'))));
  test('zaman sunucudan gelir', () => no(set(at('ali', PAIR), round('ali', { at: 5 }))));
  test('destesiz veya boş desteyle kurulamaz', async () => { await no(set(at('ali', PAIR), { round: { id: R1, by: 'ali', at: NOW, size: 3 } })); await no(set(at('ali', PAIR), round('ali', {}, {}))); });
  test('hazır cevap, sayaç veya eşleşmeyle kurulamaz', async () => {
    for (const extra of [{ votes: { [R1]: { ali: { TV_1396: true } } } }, { votes: { [R1]: { bora: { TV_1396: true } } } }, { seen: { [R1]: { bora: 3 } } }, { matches: { [R1]: { TV_1396: NOW } } }]) await no(set(at('ali', PAIR), { ...round('ali'), ...extra }));
  });
  test('başlatanın gizlediği yapım desteye giremez', async () => {
    await seed((put) => put('users/ali/friends/hidden/MOVIE_550', { title: 'X' }));
    await no(set(at('ali', PAIR), round('ali')));
    await ok(set(at('ali', PAIR), round('ali', {}, { TV_1396: card(0) })));
  });
  for (const [why, d] of [['bilinmeyen alan', { TV_1: card(0, { source: 'list' }) }], ['geçersiz anahtar', { X_1: card(0) }], ['uzun anahtar', { TV_1234567890: card(0) }], ['adsız', { TV_1: { order: 0 } }], ['uzun ad', { TV_1: card(0, { title: 'a'.repeat(201) }) }],
    ['sırasız', { TV_1: { title: 'X' } }], ['sıra 18', { TV_1: card(18) }], ['kesirli sıra', { TV_1: card(1.5) }], ['adres olan afiş', { TV_1: card(0, { poster: 'https://x/a.jpg' }) }], ['yazı süre', { TV_1: card(0, { minutes: '100' }) }], ['uzun süre', { TV_1: card(0, { minutes: 2001 }) }], ['yıl', { TV_1: card(0, { year: 12 }) }]])
    test(`geçersiz deste: ${why}`, () => no(set(at('ali', PAIR), round('ali', {}, d))));
  test('bilinmeyen alan reddedilir', async () => { await no(set(at('ali', PAIR), { ...round('ali'), note: 'x' })); await no(set(at('ali', PAIR), round('ali', { note: 'x' }))); });
  test('geçersiz deste boyu', async () => { for (const size of [0, 19, 2.5, '3', null]) await no(set(at('ali', PAIR), round('ali', { size }))); });
  test('geçersiz tur numarası', async () => { for (const id of ['x', 'r1', 5, 'R' + '1'.repeat(20)]) await no(set(at('ali', PAIR), round('ali', { id }))); });
  test('yeni tur eski cevapları ve eşleşmeleri siler', async () => {
    await running({ votes: { [R1]: { ali: { TV_1396: true }, bora: { TV_1396: true } } }, seen: { [R1]: { ali: 1, bora: 1 } }, matches: { [R1]: { TV_1396: 1 } } });
    await ok(set(at('bora', PAIR), round('bora', { id: R2, prev: R1 })));
    const node = await peek(PAIR);
    if (node.votes || node.seen || node.matches || node.round.id !== R2) throw new Error(JSON.stringify(node));
  });
  test('eski cevaplar dururken tur değiştirilemez', async () => {
    await voted({ TV_1396: true }, { TV_1396: true });
    await no(update(at('ali', PAIR), { round: { id: R2, prev: R1, by: 'ali', at: NOW, size: 3 }, deck: deck() }));
  });
  test('görülmeyen tur ezilemez (ikisi aynı anda başlatınca)', async () => {
    await ok(set(at('ali', PAIR), round('ali')));
    await no(set(at('bora', PAIR), round('bora', { id: R2 })));
    await no(set(at('bora', PAIR), round('bora', { id: R2, prev: 'r' + '9'.repeat(20) })));
  });
  test('aynı numarayla yeniden kurulamaz', async () => { await running(); await no(set(at('ali', PAIR), round('ali', { prev: R1 }))); });
  test('deste ve tur bilgisi sonradan değişmez', async () => {
    await running();
    for (const [path, value] of [['deck/TV_1396/title', 'Y'], ['deck/TV_9', card(5)], ['deck/TV_1396', null], ['deck', null], ['deck', deck()], ['round/by', 'ali'], ['round/at', NOW], ['round', null], ['round/id', R2]]) await no(set(at('ali', sql(path)), value));
  });
  test('iki taraf da siler, başkası silemez', async () => {
    await running(); await no(remove(at('cem', PAIR))); await no(remove(at('anon', PAIR))); await ok(remove(at('bora', PAIR)));
    await running(); await ok(remove(at('ali', PAIR))); await ok(remove(at('ali', PAIR)));
  });
  test('arkadaşlık bitince aynı yazmada silinir, sonra da silinebilir', async () => {
    await running(); await ok(update(at('ali', '/'), { 'friends/ali/bora': null, 'friends/bora/ali': null, [PAIR]: null }));
    await running(); await ok(remove(at('ali', PAIR)));
  });
  test('yasaklı da kendi turunu silebilir', async () => { await running(); await seed((put) => put('bans/ali', 1)); await ok(remove(at('ali', PAIR))); });
});

describe('birlikte: cevap', () => {
  beforeEach(() => running());
  const vote = (uid, key, value, who = uid, r = R1) => set(at(uid, sql(`votes/${r}/${who}/${key}`)), value);
  test('kendi cevabını yazar', async () => { await ok(vote('ali', 'TV_1396', true)); await ok(vote('bora', 'TV_1396', false)); });
  test('cevap ve sayaç birlikte yazılır', () => ok(update(at('ali', '/'), { [sql(`votes/${R1}/ali/TV_1396`)]: true, [sql(`seen/${R1}/ali`)]: 1 })));
  test('karşının adına cevap yazılamaz', () => no(vote('ali', 'TV_1396', true, 'bora')));
  for (const first of [true, false]) test(`verilmiş ${first} cevabı değiştirilemez ve silinemez`, async () => {
    await ok(vote('ali', 'TV_1396', first));
    for (const value of [!first, first, null]) await no(vote('ali', 'TV_1396', value));
    await no(remove(at('ali', sql(`votes/${R1}/ali`)))); await no(remove(at('ali', sql(`votes/${R1}`)))); await no(remove(at('ali', sql('votes'))));
    await no(update(at('ali', '/'), { [sql(`votes/${R1}/ali`)]: { TV_1396: !first } }));
  });
  test('karşının cevabı silinemez', async () => { await ok(vote('bora', 'TV_1396', true)); await no(vote('ali', 'TV_1396', null, 'bora')); await no(remove(at('ali', sql(`votes/${R1}/bora`)))); });
  test('destede olmayan yapıma cevap verilemez', () => no(vote('ali', 'TV_777', true)));
  for (const value of ['true', 1, { a: 1 }]) test(`cevap yalnız doğru/yanlış: ${JSON.stringify(value)}`, () => no(vote('ali', 'TV_1396', value)));
  for (const [role, uid] of Object.entries(everyone)) if (uid && uid !== 'ali' && uid !== 'bora') test(`${role} cevap yazamaz`, () => no(vote(uid, 'TV_1396', true)));
  test('eski turun cevabı, sayacı ve eşleşmesi yeni tura yazılamaz', async () => {
    await ok(set(at('ali', PAIR), round('ali', { id: R2, prev: R1 })));
    await no(vote('bora', 'TV_1396', true));
    await no(set(at('bora', sql(`seen/${R1}/bora`)), 1));
    await no(set(at('bora', sql(`matches/${R1}/TV_1396`)), NOW));
    await ok(vote('bora', 'TV_1396', true, 'bora', R2));
  });
  test('sayaç: kendisininki, 1-18 arası tam sayı', async () => {
    await ok(set(at('ali', sql(`seen/${R1}/ali`)), 18));
    for (const value of [0, 19, 1.5, '3', true, null]) await no(set(at('ali', sql(`seen/${R1}/ali`)), value));
    await no(set(at('ali', sql(`seen/${R1}/bora`)), 3));
  });
});

describe('birlikte: eşleşme', () => {
  const match = (uid, key = 'TV_1396') => set(at(uid, sql(`matches/${R1}/${key}`)), NOW);
  test('ikisi de "Olur" dediyse iki taraf da yazar', async () => { await voted({ TV_1396: true }, { TV_1396: true }); await ok(match('ali')); await voted({ TV_1396: true }, { TV_1396: true }); await ok(match('bora')); });
  for (const [why, ali, bora] of [['yalnız ali', { TV_1396: true }, {}], ['yalnız bora', {}, { TV_1396: true }], ['bora olmaz', { TV_1396: true }, { TV_1396: false }], ['ali olmaz', { TV_1396: false }, { TV_1396: true }], ['hiçbiri', {}, {}], ['başka yapım', { TV_1396: true }, { MOVIE_550: true }]])
    test(`reddedilir: ${why}`, async () => { await voted(ali, bora); await no(match('ali')); await no(match('bora')); });
  test('cevapla aynı yazmada denenemez: cevap verilmeden bilgi alınamaz', async () => {
    await voted({}, { TV_1396: true });
    await no(update(at('ali', '/'), { [sql(`votes/${R1}/ali/TV_1396`)]: true, [sql(`matches/${R1}/TV_1396`)]: NOW }));
    if ((await peek(sql(`votes/${R1}/ali`))) !== null) throw new Error('cevap yazılmış');
  });
  test('değiştirilemez, silinemez, zamanı uydurulamaz', async () => {
    await voted({ TV_1396: true, MOVIE_550: true }, { TV_1396: true, MOVIE_550: true });
    await no(set(at('ali', sql(`matches/${R1}/TV_1396`)), 5));
    await ok(match('ali')); await no(match('bora')); await no(remove(at('ali', sql(`matches/${R1}/TV_1396`)))); await no(remove(at('ali', sql('matches'))));
  });
  test('başkaları yazamaz', async () => { await voted({ TV_1396: true }, { TV_1396: true }); for (const uid of ['cem', 'fuat', 'anon', 'gul']) await no(match(uid)); });
  test('ikisi aynı anda "Olur" derse eşleşme kaybolmaz (20 kez)', async () => {
    const keys = Array.from({ length: 18 }, (_, i) => `MOVIE_${600 + i}`);
    for (let turn = 0; turn < 20; turn++) {
      const key = keys[turn % 18];
      await seed((put) => put(PAIR, { round: { id: R1, by: 'ali', at: 1 }, deck: Object.fromEntries(keys.map((k, i) => [k, card(i)])) }));
      const say = async (uid) => { await set(at(uid, sql(`votes/${R1}/${uid}/${key}`)), true); return set(at(uid, sql(`matches/${R1}/${key}`)), NOW).then(() => 1, () => 0); };
      const wrote = (await Promise.all([say('ali'), say('bora')])).reduce((a, b) => a + b);
      if (wrote !== 1 || !(await peek(sql(`matches/${R1}/${key}`)))) throw new Error(`tur ${turn}: ${wrote}`);
    }
  });
});

// --- Ortak listeler ---

const LIST = 'l' + 'a'.repeat(19);
const LIST2 = 'l' + 'b'.repeat(19);
const rev = (n) => String(n).padStart(16, '0');
const entry = (by, o = {}) => ({ title: 'Yapım', poster: '/a.jpg', by, at: 1000, ...o });
const fresh = (o = {}) => ({ name: 'Korku gecesi', owner: 'ali', createdAt: 1000, updatedAt: NOW, rev: rev(0), members: { ali: { name: 'ALI', at: NOW } }, items: { TV_1: entry('ali') }, ...o });
const invite = (o = {}) => ({ from: 'ali', fromName: 'ALI', listName: 'Korku gecesi', at: NOW, ...o });
const listPath = (path = '') => `sharedLists/${LIST}${path ? '/' + path : ''}`;
const invitePath = (uid, id = LIST) => `listInvites/${uid}/${id}`;
/** ali sahip, bora ve hale üye; hale ile bora arkadaş değil. ivan ali'nin arkadaşı ama üye değil. */
const shared = () => seed(async (put) => {
  for (const uid of ['hale', 'ivan']) {
    await put(`users/${uid}/friends/settings`, settings());
    await put(`profiles/${uid}`, { username: uid, name: uid.toUpperCase() });
    await put(`friends/ali/${uid}`, 1); await put(`friends/${uid}/ali`, 1);
  }
  await put(listPath(), fresh({ updatedAt: 1000, members: { ali: { name: 'ALI', at: 1 }, bora: { name: 'BORA', at: 1 }, hale: { name: 'HALE', at: 1 } }, items: { TV_1: entry('ali'), TV_2: entry('bora'), TV_3: entry('hale') } }));
});
let counter = 1;
const edit = (uid, items, o = {}) => update(at(uid, '/'), { ...Object.fromEntries(Object.entries(items).map(([k, v]) => [listPath(`items/${k}`), v])), [listPath('updatedAt')]: NOW, [listPath('rev')]: rev(counter++), ...o });
const invited = (uid = 'ivan') => seed((put) => put(invitePath(uid), invite({ at: 1 })));
const join = (uid, o = {}) => update(at(uid, '/'), { [listPath(`members/${uid}`)]: { name: uid.toUpperCase(), at: NOW }, [invitePath(uid)]: null, [`users/${uid}/sharedLists/${LIST}`]: NOW, ...o });

describe('ortak liste: okuma', () => {
  beforeEach(async () => { await shared(); await invited(); });
  for (const path of ['', 'name', 'members', 'members/hale', 'items', 'items/TV_1', 'owner']) {
    for (const [role, uid] of [...Object.entries(everyone), ['üye', 'hale'], ['davetli ama kabul etmemiş', 'ivan'], ['yönetici', ADMIN]]) {
      const can = ['ali', 'bora', 'hale'].includes(uid);
      test(`${path || 'liste'}: ${role} ${can ? 'okur' : 'okuyamaz'}`, () => (can ? ok : no)(get(at(uid, listPath(path)))));
    }
  }
  test('üst düzeyler listelenemez', async () => { for (const uid of ['ali', 'bora', ADMIN, 'anon']) for (const node of ['sharedLists', 'listInvites', 'listLocks']) { await no(get(at(uid, node))); await no(get(query(at(uid, node), orderByKey(), limitToFirst(1)))); } });
  test('herkes yalnız kendi üyelik kaydına bakabilir', async () => { await ok(get(at('ivan', listPath('members/ivan')))); await no(get(at('ivan', listPath('members/bora')))); await no(get(at('anon', listPath('members/anon')))); });
  test('sahibiyle arkadaşlığı biten üye okuyamaz ve yazamaz', async () => {
    await seed((put) => put('friends/ali/bora', null));
    await no(get(at('bora', listPath()))); await no(edit('bora', { TV_9: entry('bora') }));
  });
  test('çıkarılan üye okuyamaz', async () => { await ok(remove(at('ali', listPath('members/bora')))); await no(get(at('bora', listPath()))); });
  test('davetler: alan okur, sahibi tek tek bakar, başkası okuyamaz', async () => {
    await ok(get(at('ivan', 'listInvites/ivan'))); await ok(get(at('ali', invitePath('ivan')))); await ok(get(at('ali', invitePath('cem'))));
    for (const uid of ['ali', 'bora', 'cem', 'anon', null]) await no(get(at(uid, 'listInvites/ivan')));
    for (const uid of ['bora', 'cem', 'anon']) await no(get(at(uid, invitePath('ivan'))));
  });
});

describe('ortak liste: kurma ve bitirme', () => {
  const convert = (uid, list = fresh(), extra = {}) => update(at(uid, '/'), { [listPath()]: list, [`users/${uid}/lists/${LIST}`]: { updatedAt: 5 }, [`users/${uid}/sharedLists/${LIST}`]: NOW, ...extra });
  test('kendi listesi tek yazmada ortak olur ve davet gider', () => ok(convert('ali', fresh(), { [invitePath('bora')]: invite() })));
  test('ikinci kez kurulamaz: liste ikiye bölünmez', async () => { await ok(convert('ali')); await no(convert('ali')); });
  test('davet reddedilirse listenin kendisi de ortak olmaz', async () => {
    await no(convert('ali', fresh(), { [invitePath('cem')]: invite() }));
    if (await peek(listPath()) || await peek(`users/ali/lists/${LIST}`)) throw new Error('yarım yazma');
  });
  for (const [why, uid, list] of [['başkasının adına', 'ali', fresh({ owner: 'bora' })], ['hazır üyeyle', 'ali', fresh({ members: { ali: { name: 'ALI', at: NOW }, bora: { name: 'BORA', at: NOW } } })], ['kendisi üye olmadan', 'ali', fresh({ members: { bora: { name: 'BORA', at: NOW } } })],
    ['adsız', 'ali', fresh({ name: '' })], ['41 harfli adla', 'ali', fresh({ name: 'a'.repeat(41) })], ['başkasının eklediği yapımla', 'ali', fresh({ items: { TV_1: entry('bora') } })], ['bilinmeyen alanla', 'ali', fresh({ note: 'x' })],
    ['izlendi bilgisiyle', 'ali', fresh({ items: { TV_1: entry('ali', { watched: true }) } })], ['geçersiz yapım anahtarıyla', 'ali', fresh({ items: { X_1: entry('ali') } })], ['uydurma adla', 'ali', fresh({ members: { ali: { name: 'Sahte', at: NOW } } })],
    ['yasaklıyken', 'fuat', fresh({ owner: 'fuat', members: { fuat: { name: 'FUAT', at: NOW } }, items: null })], ['anonim', 'anon', fresh({ owner: 'anon', members: { anon: { name: 'X', at: NOW } }, items: null })], ['özellik kapalıyken', 'gul', fresh({ owner: 'gul', members: { gul: { name: 'GUL', at: NOW } }, items: null })]])
    test(`kurulamaz: ${why}`, () => no(convert(uid, list)));
  test('geçersiz numarayla kurulamaz', () => no(set(at('ali', 'sharedLists/abc'), fresh())));
  const end = (uid, r, o = {}) => update(at(uid, '/'), { [listPath()]: null, [`listLocks/${uid}/${LIST}/${r}`]: null, [`users/${uid}/sharedLists/${LIST}`]: null, [`users/${uid}/lists/${LIST2}`]: { name: 'Korku gecesi', createdAt: 1, updatedAt: 2 }, ...o });
  test('sahibi tek yazmada kendi listesine çevirir', async () => { await shared(); await ok(end('ali', rev(0))); if (await peek('listLocks')) throw new Error('kilit izi kaldı'); });
  test('o arada yapım eklendiyse bitirme reddedilir, liste olduğu gibi kalır', async () => {
    await shared(); await ok(edit('bora', { TV_9: entry('bora') })); await no(end('ali', rev(0)));
    if (!(await peek(listPath('items/TV_9'))) || await peek(`users/ali/lists/${LIST2}`)) throw new Error('yarım yazma');
  });
  test('üye ve yabancı bitiremez, kilide veri yazılamaz', async () => {
    await shared(); for (const uid of ['bora', 'hale', 'cem', 'anon']) await no(remove(at(uid, listPath())));
    await no(end('bora', rev(0))); await no(set(at('ali', `listLocks/ali/${LIST}/${rev(0)}`), true)); await no(remove(at('bora', `listLocks/ali/${LIST}/${rev(0)}`)));
  });
  test('özelliği kapalı veya yasaklı sahip de bitirebilir', async () => { await shared(); await seed(async (put) => { await put('bans/ali', 1); await put('users/ali/friends', null); }); await ok(end('ali', rev(0))); });
  test('owner ve createdAt değişmez', async () => {
    await shared();
    for (const [path, value] of [['owner', 'bora'], ['owner', 'ali'], ['owner', null], ['createdAt', 5], ['createdAt', null], ['members', null], ['items', null], ['rev', null], ['updatedAt', null], ['note', 'x']]) await no(set(at('ali', listPath(path)), value));
    await no(set(at('bora', listPath('owner')), 'bora')); await no(set(at('ali', listPath()), fresh({ owner: 'ali' })));
  });
  test('adı yalnız sahibi değiştirir', async () => {
    await shared(); await ok(set(at('ali', listPath('name')), 'Yeni')); for (const uid of ['bora', 'hale', 'cem', 'anon', 'fuat']) await no(set(at(uid, listPath('name')), 'X'));
    for (const name of ['', 'a'.repeat(41), 5, null]) await no(set(at('ali', listPath('name')), name));
  });
});

describe('ortak liste: davet ve üyelik', () => {
  beforeEach(shared);
  test('sahibi arkadaşını çağırır ve geri çeker', async () => { await ok(set(at('ali', invitePath('ivan')), invite())); await ok(set(at('ali', invitePath('ivan')), invite())); await ok(remove(at('ali', invitePath('ivan')))); });
  for (const [why, uid, to, o] of [['üye', 'bora', 'hale', { from: 'bora', fromName: 'BORA' }], ['üye, sahibin adına', 'bora', 'ivan', {}], ['yabancı', 'cem', 'ivan', { from: 'cem', fromName: 'CEM' }], ['anonim', 'anon', 'ivan', {}]])
    test(`davet edemez: ${why}`, () => no(set(at(uid, invitePath(to)), invite(o))));
  for (const [why, to] of [['arkadaş olmayan', 'cem'], ['eski arkadaş', 'dila'], ['engellenen', 'ece'], ['özelliği kapalı', 'gul'], ['kendisi', 'ali'], ['zaten üye', 'bora']]) test(`davet edilemez: ${why}`, () => no(set(at('ali', invitePath(to)), invite())));
  test('karşılıksız arkadaşlıkta ve engelde davet yok', async () => {
    await seed((put) => put('friends/ivan/ali', null)); await no(set(at('ali', invitePath('ivan')), invite()));
    await seed(async (put) => { await put('friends/ivan/ali', 1); await put('blocks/ivan/ali', 1); }); await no(set(at('ali', invitePath('ivan')), invite()));
  });
  test('yasaklı veya özelliği kapalı sahip davet edemez', async () => {
    await seed((put) => put('bans/ali', 1)); await no(set(at('ali', invitePath('ivan')), invite()));
    await seed(async (put) => { await put('bans/ali', null); await put('users/ali/friends/settings/on', false); }); await no(set(at('ali', invitePath('ivan')), invite()));
  });
  for (const o of [{ from: 'bora' }, { fromName: 'Sahte' }, { listName: 'Başka' }, { at: 5 }, { note: 'x' }, { listName: null }]) test(`geçersiz davet: ${JSON.stringify(o)}`, () => no(set(at('ali', invitePath('ivan')), invite(o))));
  test('olmayan listeye davet yok', () => no(set(at('ali', invitePath('ivan', LIST2)), invite())));
  test('çağrılan reddeder, başkası silemez', async () => { await invited(); await no(remove(at('bora', invitePath('ivan')))); await no(remove(at('anon', invitePath('ivan')))); await ok(remove(at('ivan', invitePath('ivan')))); });

  test('davetli kabul edince üye olur ve okur', async () => { await invited(); await ok(join('ivan')); await ok(get(at('ivan', listPath()))); });
  test('davetsiz üye olunamaz', async () => { await no(join('ivan')); await no(join('cem')); await no(set(at('ivan', listPath('members/ivan')), { name: 'IVAN', at: NOW })); });
  test('davet silinmeden üye olunamaz', async () => { await invited(); await no(set(at('ivan', listPath('members/ivan')), { name: 'IVAN', at: NOW })); });
  test('kimse başkasını üye yapamaz', async () => {
    await invited(); for (const uid of ['ali', 'bora', 'cem']) { await no(set(at(uid, listPath('members/ivan')), { name: 'IVAN', at: NOW })); await no(update(at(uid, '/'), { [listPath('members/ivan')]: { name: 'IVAN', at: NOW }, [invitePath('ivan')]: null })); }
  });
  test('üye adı görünen adla aynı olmalı', async () => { await invited(); await no(join('ivan', { [listPath('members/ivan')]: { name: 'Ali', at: NOW } })); await no(join('ivan', { [listPath('members/ivan')]: { name: 'IVAN', at: NOW, x: 1 } })); await no(join('ivan', { [listPath('members/ivan')]: { name: 'IVAN', at: 5 } })); });
  for (const [why, path, value] of [['yasaklı', 'bans/ivan', 1], ['özelliği kapalı', 'users/ivan/friends/settings/on', false], ['arkadaşlığı bitmiş', 'friends/ali/ivan', null], ['listesi kalkmış', listPath(), null]])
    test(`katılamaz: ${why}`, async () => { await invited(); await seed((put) => put(path, value)); await no(join('ivan')); });
  test('sahte davetle katılınamaz', async () => { await seed((put) => put(invitePath('ivan'), invite({ from: 'bora', at: 1 }))); await no(join('ivan')); });
  test('üyelik kaydı sonradan değişmez', async () => { await no(set(at('bora', listPath('members/bora/name')), 'X')); await no(set(at('bora', listPath('members/bora')), { name: 'BORA', at: NOW })); });
  test('üye ayrılır, sahibi çıkarır, sahibi ayrılamaz', async () => {
    await ok(remove(at('bora', listPath('members/bora')))); await no(remove(at('hale', listPath('members/ali')))); await no(remove(at('ali', listPath('members/ali'))));
    await ok(remove(at('ali', listPath('members/hale')))); await ok(remove(at('ali', listPath('members/hale'))));
  });
  test('üye başka üyeyi çıkaramaz', async () => { await no(remove(at('bora', listPath('members/hale')))); await no(remove(at('cem', listPath('members/hale')))); });
  test('ayrılırken adı ve uid aynı yazmada silinir', async () => {
    await ok(update(at('bora', '/'), { [listPath('members/bora')]: null, [listPath('items/TV_2/by')]: null, [`users/bora/sharedLists/${LIST}`]: null }));
    const list = JSON.stringify(await peek(listPath())); if (/bora/i.test(list) || !list.includes('TV_2')) throw new Error(list);
  });
  test('sahibi çıkarırken de silinir, o arada silinmiş yapım engel olmaz', () => ok(update(at('ali', '/'), { [listPath('members/bora')]: null, [listPath('items/TV_2/by')]: null, [listPath('items/TV_99/by')]: null })));
  test('üyeliği duran kimsenin adı yapımdan kaldırılamaz, başkası yazılamaz', async () => {
    for (const uid of ['ali', 'bora', 'hale', 'cem']) { await no(remove(at(uid, listPath('items/TV_2/by')))); await no(set(at(uid, listPath('items/TV_2/by')), uid)); }
  });
  test('kalan üye ayrılandan artan uid kaydını temizler, yabancı temizleyemez', async () => {
    await seed((put) => put(listPath('members/bora'), null)); await no(remove(at('cem', listPath('items/TV_2/by')))); await ok(remove(at('hale', listPath('items/TV_2/by'))));
  });
  test('yasaklı üye ayrılabilir', async () => { await seed((put) => put('bans/bora', 1)); await ok(update(at('bora', '/'), { [listPath('members/bora')]: null, [listPath('items/TV_2/by')]: null })); });
});

describe('ortak liste: yapımlar', () => {
  beforeEach(shared);
  test('her üye ekler', async () => { for (const [i, uid] of ['ali', 'bora', 'hale'].entries()) await ok(edit(uid, { [`MOVIE_${i + 1}`]: entry(uid) })); });
  test('başkasının adına eklenemez', async () => { await no(edit('bora', { MOVIE_1: entry('ali') })); await no(edit('ali', { MOVIE_1: entry('bora') })); });
  test('ekleyen ve sahibi çıkarır, öbür üye çıkaramaz', async () => {
    await no(edit('hale', { TV_2: null })); await no(edit('bora', { TV_1: null })); await ok(edit('bora', { TV_2: null })); await ok(edit('ali', { TV_3: null })); await ok(edit('hale', { TV_3: null }));
  });
  test('var olan yapımın üstüne yazılamaz', async () => { for (const uid of ['ali', 'bora', 'hale']) { await no(edit(uid, { TV_2: entry(uid) })); await no(set(at(uid, listPath('items/TV_2/title')), 'X')); await no(set(at(uid, listPath('items/TV_2/at')), 5)); } });
  test('rev değişmeden eklenemez ve çıkarılamaz', async () => { await no(set(at('ali', listPath('items/MOVIE_1')), entry('ali'))); await no(remove(at('ali', listPath('items/TV_1')))); await no(edit('ali', { MOVIE_1: entry('ali') }, { [listPath('rev')]: rev(0) })); });
  for (const [role, uid] of Object.entries(everyone)) if (!['ali', 'bora'].includes(uid) && uid) test(`${role} ekleyemez ve çıkaramaz`, async () => { await no(edit(uid, { MOVIE_1: entry(uid) })); await no(edit(uid, { TV_1: null })); });
  test('davetli, kabul etmeden ekleyemez', async () => { await invited(); await no(edit('ivan', { MOVIE_1: entry('ivan') })); });
  test('yasaklı ve özelliği kapalı üye yazamaz', async () => {
    await seed((put) => put('bans/bora', 1)); await no(edit('bora', { MOVIE_1: entry('bora') })); await no(edit('bora', { TV_2: null }));
    await seed((put) => put('users/hale/friends/settings/on', false)); await no(edit('hale', { MOVIE_1: entry('hale') }));
  });
  for (const o of [{ watched: true }, { title: '' }, { title: 'a'.repeat(201) }, { title: 5 }, { poster: 'x' }, { at: 'x' }, { at: 4102444800000 }, { at: null }, { title: null }]) test(`geçersiz yapım: ${JSON.stringify(o).slice(0, 40)}`, () => no(edit('ali', { MOVIE_1: entry('ali', o) })));
  test('geçersiz rev ve zaman', async () => { for (const r of ['x', 5, rev(0) + '0']) await no(edit('ali', { MOVIE_1: entry('ali') }, { [listPath('rev')]: r })); await no(edit('ali', { MOVIE_1: entry('ali') }, { [listPath('updatedAt')]: 5 })); });
});

describe('ortak işler: engelleme, kapatma ve hesap silme', () => {
  test('engelleme turu, davetleri ve sahibi olunan listedeki üyeliği aynı yazmada kaldırır', async () => {
    await shared(); await running(); await seed((put) => put(`listInvites/bora/${LIST2}`, invite({ at: 1 })));
    await ok(update(at('ali', '/'), { 'friends/ali/bora': null, 'friends/bora/ali': null, 'blocks/ali/bora': NOW, [PAIR]: null, [`listInvites/bora/${LIST2}`]: null, [listPath('members/bora')]: null, [listPath('items/TV_2/by')]: null }));
  });
  test('üye tarafı engellerse kendi üyeliği kalkar', async () => {
    await shared(); await ok(update(at('bora', '/'), { 'friends/ali/bora': null, 'friends/bora/ali': null, 'blocks/bora/ali': NOW, [PAIR]: null, [listPath('members/bora')]: null, [listPath('items/TV_2/by')]: null, [`users/bora/sharedLists/${LIST}`]: null }));
  });
  test('hesap silme tek yazmada, yeniden denenince de geçer', async () => {
    await shared(); await running(); await seed((put) => put(invitePath('ivan'), invite({ at: 1 })));
    const wipe = { 'usernames/ali': null, 'profiles/ali': null, 'social/ali': null, 'likes/ali': null, 'blocks/ali': null, 'users/ali/friends': null, 'users/ali/sharedLists': null, 'listInvites/ivan': undefined, [invitePath('ivan')]: null, [PAIR]: null, [listPath()]: null };
    for (const uid of ['bora', 'hale', 'ivan', 'fuat']) { wipe[`friends/ali/${uid}`] = null; wipe[`friends/${uid}/ali`] = null; }
    delete wipe['listInvites/ivan'];
    await ok(update(at('ali', '/'), wipe));
    delete wipe[listPath()];
    await ok(update(at('ali', '/'), wipe));
  });
});
