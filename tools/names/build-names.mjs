// Builds app/src/main/assets/names_i18n.tsv: English / Chinese / Korean renderings of every name
// in the MdST station DB. Source of truth is Wikidata (CC0, human-curated customary names); names
// Wikidata lacks fall back to rules below. The output is plain TSV so a native speaker can review it.
//
//   npm install && node build-names.mjs            (uses cached Wikidata responses)
//   node build-names.mjs --refresh                  (re-query Wikidata)
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import * as OpenCC from 'opencc-js';
import { toHangul } from './hangul.mjs';
import { align, alignFromRomaji, englishToRomaji, loadFuriganaDict, loadKanjidic } from './furigana.mjs';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ASSETS = path.join(HERE, '../../app/src/main/assets');
const CACHE = path.join(HERE, '.cache');
const OUT = path.join(ASSETS, 'names_i18n.tsv');
const REFRESH = process.argv.includes('--refresh');

// ---------- MdST reader (protobuf-lite, enough for names) ----------
function varint(b, p) { let r = 0, s = 0, x; do { x = b[p++]; r += (x & 0x7f) * 2 ** s; s += 7 } while (x & 0x80); return [r, p] }
function fields(b) {
  const out = []; let p = 0;
  while (p < b.length) {
    let k; [k, p] = varint(b, p); const f = k >>> 3, w = k & 7;
    if (w === 0) { let v; [v, p] = varint(b, p); out.push([f, v]) }
    else if (w === 2) { let l; [l, p] = varint(b, p); out.push([f, b.subarray(p, p + l)]); p += l }
    else if (w === 5) p += 4; else if (w === 1) p += 8; else return out;
  }
  return out;
}
function names(buf) { const n = {}; for (const [f, v] of fields(buf)) if (Buffer.isBuffer(v)) n[f] = v.toString('utf8'); return n }

function readMdst(file, kind) {
  const b = fs.readFileSync(path.join(ASSETS, file)); const stLen = b.readUInt32BE(8);
  let [hl, p] = varint(b, 12); const header = fields(b.subarray(p, p + hl)); p += hl;
  const rows = [];
  for (const [f, v] of header) {
    if (f !== 3 && f !== 4) continue;
    let val = null; for (const [ef, ev] of fields(v)) if (ef === 2) val = ev;
    if (!val) continue;
    for (const [vf, vv] of fields(val)) if (vf === 3) { const n = names(vv); rows.push({ kind: f === 4 ? 'line' : 'operator', ja: n[2] || n[1] || '', en: n[1] || '' }) }
  }
  const end = p + stLen;
  while (p < end) {
    let l; [l, p] = varint(b, p); const rec = b.subarray(p, p + l); p += l;
    for (const [f, v] of fields(rec)) if (f === 8) { const n = names(v); rows.push({ kind, ja: n[2] || n[1] || '', en: n[1] || '' }) }
  }
  return rows.filter(r => r.ja);
}

// ---------- Wikidata ----------
const LANGS = ['ja', 'en', 'ko', 'zh-hk', 'zh-hant', 'zh-tw', 'zh-mo', 'zh-hans', 'zh-cn', 'zh-sg', 'zh'];
const SETS = {
  station: '{ ?s wdt:P17 wd:Q17; wdt:P81 [] } UNION { ?s wdt:P31/wdt:P279* wd:Q55488; wdt:P17 wd:Q17 } UNION { ?s wdt:P31 wd:Q1147171; wdt:P17 wd:Q17 }',
  line: '?st wdt:P17 wd:Q17; wdt:P81 ?s .',
  operator: '{ ?st wdt:P17 wd:Q17; wdt:P137 ?s } UNION { ?l wdt:P17 wd:Q17; wdt:P81 [] . ?l wdt:P137 ?s }',
};

async function sparql(query) {
  const url = 'https://query.wikidata.org/sparql?query=' + encodeURIComponent(query);
  for (let attempt = 0; attempt < 3; attempt++) {
    const res = await fetch(url, { headers: { Accept: 'text/tab-separated-values', 'User-Agent': 'TripJPReader-names/1.0 (LotusFern Studio)' } });
    if (res.ok) return res.text();
    await new Promise(r => setTimeout(r, 5000));
  }
  throw new Error('Wikidata query failed: ' + query.slice(0, 120));
}

async function labels(set) {
  fs.mkdirSync(CACHE, { recursive: true });
  const byLang = {};
  for (const lang of LANGS) {
    const file = path.join(CACHE, `${set}_${lang}.tsv`);
    if (REFRESH || !fs.existsSync(file)) {
      const q = `SELECT DISTINCT ?s ?l WHERE { ${SETS[set]} ?s rdfs:label ?l FILTER(LANG(?l)="${lang}") }`;
      fs.writeFileSync(file, await sparql(q));
    }
    const m = new Map();
    for (const line of fs.readFileSync(file, 'utf8').split('\n')) {
      const x = line.match(/entity\/(Q\d+)>\t"(.*)"@/);
      if (x) m.set(x[1], x[2].replace(/\\"/g, '"'));
    }
    byLang[lang] = m;
  }
  return byLang;
}

// Wikidata P1814 "name in kana" — the whole-name reading that furigana is split from.
async function kanaLabels(set) {
  const file = path.join(CACHE, `${set}_kana.tsv`);
  if (REFRESH || !fs.existsSync(file)) {
    fs.writeFileSync(file, await sparql(`SELECT DISTINCT ?s ?l WHERE { ${SETS[set]} ?s wdt:P1814 ?l }`));
  }
  const m = new Map();
  for (const line of fs.readFileSync(file, 'utf8').split('\n')) {
    const x = line.match(/entity\/(Q\d+)>\t"(.*)"/);
    if (x) m.set(x[1], x[2]);
  }
  return m;
}

async function loadFuriganaDictCached() {
  const base = 'https://github.com/Doublevil/JmdictFurigana/releases/latest/download/';
  const files = [];
  for (const name of ['JmnedictFurigana.json', 'JmdictFurigana.json']) {
    const file = path.join(CACHE, name);
    if (!fs.existsSync(file)) fs.writeFileSync(file, Buffer.from(await (await fetch(base + name)).arrayBuffer()));
    files.push(file);
  }
  return loadFuriganaDict(...files);
}

async function loadKanjidicCached(opts) {
  const file = path.join(CACHE, 'kanjidic2.xml.gz');
  if (!fs.existsSync(file)) {
    const res = await fetch('http://www.edrdg.org/kanjidic/kanjidic2.xml.gz');
    fs.writeFileSync(file, Buffer.from(await res.arrayBuffer()));
  }
  return loadKanjidic(file, opts);
}


// ---------- name cleanup ----------
const PAREN = /\s*[（(][^）)]*[)）]\s*/g;
const KANA = /[぀-ヿㇰ-ㇿｦ-ﾟ]/;
const KATAKANA = /[゠-ヿㇰ-ㇿｦ-ﾟ]/;

const clean = {
  ja: s => s.normalize('NFKC').replace(PAREN, '').replace(/(駅|停留場|停留所|電停|信号場)$/, '').trim(),
  en: s => s.replace(PAREN, ' ').replace(/\s+(Station|Stop|Tram Stop|Signal Box|Signal Station)$/i, '').replace(/\s+/g, ' ').trim(),
  ko: s => s.replace(PAREN, '').replace(/(역|정류장|정류소|신호장)$/, '').trim(),
  zh: s => s.replace(PAREN, '').replace(/(火車站|车站|車站|站|駅|停留場|電停|电停|信號場|信号场)$/, '').trim(),
};

// MdST names carry admin noise: "犬山遊園　　2008.12.28廃止", "越前下山　　九頭竜線", "野並 6号線".
function mdstCore(ja) {
  return ja.normalize('NFKC').split(/\s+/)[0].replace(PAREN, '').replace(/(\d{4}\.\d{1,2}\.\d{1,2})?廃止$/, '').replace(/駅$/, '').trim();
}

// Spelling variants that refer to the same place: ケ/ヶ/が, ノ/の, ツ/ッ, 旧字体.
const canon = s => s
  .replace(/[ヶケヵがガ]/g, 'ヶ').replace(/[ノの]/g, 'の').replace(/[ツッつっ]/g, 'つ')
  .replace(/鐵/g, '鉄').replace(/[・･\s]/g, '').replace(/線$/, '');

const latin = s => (s || '').normalize('NFD').replace(/\p{Mn}/gu, '').toLowerCase().replace(/[^a-z]/g, '')
  .replace(/(station|line|railway|railroad|electricrailway|bus|co|ltd)$/g, '');

// ---------- English sanity ----------
// The MdST English column is partly machine-translated ("土師ノ里" → "Village of shame"). A name
// is trusted only if every word is plausible Hepburn, or the Japanese has katakana (loanwords).
const MORA = /^(?:[kstpgzdbhmrjf](?=[kstpgzdbhmrjf]))?(?:t(?=ch))?(?:ky|gy|sh|ch|ts|ny|hy|by|py|my|ry|dz|j|f|w|v|k|g|s|z|t|d|n|h|b|p|m|r|y)?[aiueo]|^n|^m(?=[bmp])/;
function isRomajiWord(w) {
  w = w.normalize('NFD').replace(/\p{Mn}/gu, '').toLowerCase().replace(/[^a-z]/g, '');
  for (let i = 0; i < w.length;) {
    const m = w.slice(i).match(MORA);
    if (!m) return false;
    i += m[0].length;
  }
  return true;
}
const SUSPECT = /\b(before|of|the|only|every|months?|about|refers?|maybe|even|results|shame|palace|mouth|village|township|slope|lily|nun|torrent|ramie|fox|bell|four|tower|ninja|hill|oh|first|peace|beach|traffic|vehicles|ministry|previous|common|garage)\b/i;
function trustedEnglish(ja, en, kind) {
  if (!en || SUSPECT.test(en)) return false;
  if (kind !== 'S') return true;
  const words = en.split(/[\s\-–·・]+/).filter(Boolean);
  if (words.every(isRomajiWord)) return true;
  return KATAKANA.test(ja) || /[A-Za-zＡ-Ｚａ-ｚ]/.test(ja);
}
const CORP = { en: /,?\s+(Inc\.?|Co\.?,? Ltd\.?|Co\.|Ltd\.?)$/i, zh: /(株式會社|株式会社|有限公司)$/, ko: /^주식회사\s*|\s*주식회사$/ };
const tidyEnglish = en => en.replace(/(\p{Ll})(\p{Lu}|\d)/gu, '$1 $2').replace(/\(\s+/g, '(').replace(/\s+\)/g, ')').replace(/\s+/g, ' ').trim();

// ---------- Chinese fallback ----------
const toHant = OpenCC.Converter({ from: 'jp', to: 'hk' });
const cnToHk = OpenCC.Converter({ from: 'cn', to: 'hk' });
const hkToCn = OpenCC.Converter({ from: 'hk', to: 'cn' });

// Katakana loanwords common in transit names → customary Chinese (Hong Kong usage; converted to CN below).
const ZH_WORDS = [
  ['リムジンバス', '機場巴士'], ['シャトルバス', '穿梭巴士'], ['バスターミナル', '巴士總站'], ['バスセンター', '巴士中心'], ['バス', '巴士'],
  ['タクシー', '的士'], ['モノレール', '單軌電車'], ['ロープウェイ', '纜車'], ['ロープウエー', '纜車'], ['ロープウェー', '纜車'], ['ケーブル', '纜車'],
  ['フェリーターミナル', '渡輪碼頭'], ['フェリー', '渡輪'], ['ライナー', '線'], ['ライン', '線'], ['エクスプレス', '快線'],
  ['ターミナルビル', '客運大樓'], ['ターミナル', '總站'], ['センター', '中心'], ['ビル', '大樓'], ['ホテル', '酒店'], ['ホール', '會堂'],
  ['ニュータウン', '新市鎮'], ['タウン', '城'], ['シティー', '城'], ['シティ', '城'], ['パーク', '公園'], ['ガーデン', '花園'],
  ['スポーツ', '體育'], ['ショッピングセンター', '購物中心'], ['ショッピングモール', '購物中心'], ['プラザ', '廣場'],
  ['インター', '交流道'], ['トンネル', '隧道'], ['ダム', '水壩'], ['ゴルフ場', '高爾夫球場'], ['ゴルフ', '高爾夫'], ['テニス', '網球'],
  ['キャンパス', '校園'], ['シーサイド', '海濱'], ['ポート', '港'], ['アイランド', '島'], ['ドーム', '巨蛋'], ['プール', '泳池'],
  ['コミュニティ', '社區'], ['リハビリ', '復康'], ['スタジアム', '體育場'], ['サーキット', '賽車場'], ['ステーション', '站'],
  ['テクノ', '科技'], ['サイエンス', '科學'], ['リサーチ', '研究'], ['ハイツ', '住宅'], ['ロッジ', '山莊'], ['マリーナ', '遊艇碼頭'],
];
function zhFallback(ja) {
  let s = ja.normalize('NFKC');
  s = s.replace(/(.)々/g, '$1$1');
  s = s.replace(/(?<=[一-鿿])[ツッケヶヵ](?=[一-鿿])/g, '');
  s = s.replace(/(?<=[一-鿿])[ノのがガ](?=[一-鿿])/g, '之');
  for (const [k, v] of ZH_WORDS) s = s.split(k).join(v);
  if (KANA.test(s)) return null;
  const hant = toHant(s);
  return { hant, hans: hkToCn(hant) };
}

// ---------- Korean fallback ----------
const KO_WORDS = {
  bus: '버스', station: '역', line: '선', railway: '철도', monorail: '모노레일', center: '센터', centre: '센터', terminal: '터미널',
  airport: '공항', port: '포트', island: '아일랜드', park: '파크', town: '타운', city: '시티', hotel: '호텔', express: '익스프레스',
  liner: '라이너', cable: '케이블', ferry: '페리', resort: '리조트', seaside: '시사이드', tokyo: '도쿄', osaka: '오사카',
  international: '국제선', domestic: '국내선', building: '빌딩', no: '', jr: 'JR',
};
function koFallback(en) {
  const out = [];
  for (const word of en.split(/\s+/)) {
    const bare = word.toLowerCase().replace(/[^a-zÀ-ɏ'-]/g, '');
    const lead = word.match(/^[^A-Za-zÀ-ɏ]*/)[0], tail = word.match(/[^A-Za-zÀ-ɏ]*$/)[0];
    if (!bare) { out.push(word); continue }
    if (bare in KO_WORDS) { out.push(lead + KO_WORDS[bare] + tail); continue }
    const h = toHangul(bare.replace(/-/g, ''));
    if (h == null) return null;
    out.push(lead + h + tail);
  }
  return out.join(' ').replace(/\s+/g, ' ').trim();
}

// ---------- assemble ----------
function pick(byLang, q, order, fix) {
  for (const l of order) { const v = byLang[l].get(q); if (v) return { lang: l, value: fix(v) } }
  return null;
}
// Simplified→Traditional is lossy (里 → 裏 in 土師ノ里), so Traditional comes from a Traditional
// label, else from the Japanese kanji, and only as a last resort from a Simplified label.
function zhFromWikidata(byLang, q, jaCore) {
  const hk = pick(byLang, q, ['zh-hk', 'zh-hant', 'zh-tw', 'zh-mo'], clean.zh)?.value;
  const cn = pick(byLang, q, ['zh-cn', 'zh-hans', 'zh-sg'], clean.zh)?.value;
  const any = pick(byLang, q, ['zh'], clean.zh)?.value;
  if (!hk && !cn && !any) return null;
  const anyIsTrad = any && cnToHk(any) === any;
  const hant = hk ?? (anyIsTrad ? any : null) ?? zhFallback(jaCore)?.hant ?? cnToHk(cn ?? any);
  const hans = cn ?? (any && !anyIsTrad ? any : null) ?? hkToCn(hant);
  return { hant, hans };
}

function index(byLang, clean0) {
  const m = new Map();
  for (const [q, ja] of byLang.ja) {
    const k = canon(clean0(ja));
    if (!m.has(k)) m.set(k, []);
    m.get(k).push(q);
  }
  return m;
}

function bestCandidate(cands, byLang, mdstEn) {
  if (!cands?.length) return null;
  const target = latin(mdstEn);
  let best = null, score = -1;
  for (const q of cands) {
    const en = latin(clean.en(byLang.en.get(q) || ''));
    let s = !en ? 0 : en === target ? 4 : (target && (en.startsWith(target) || target.startsWith(en))) ? 3 : 1;
    if (byLang.ko.has(q)) s += 0.1;
    if (s > score) { score = s; best = q }
  }
  return best;
}

const main = async () => {
  const mdst = [...readMdst('suica_rail.mdst', 'rail'), ...readMdst('suica_bus.mdst', 'bus')];
  const wd = { station: await labels('station'), line: await labels('line'), operator: await labels('operator') };
  const kanaOf = { station: await kanaLabels('station'), line: await kanaLabels('line'), operator: await kanaLabels('operator') };
  const kanjidic = await loadKanjidicCached();
  const kanjidicStrict = await loadKanjidicCached({ nanori: false });
  const furiganaDict = await loadFuriganaDictCached();
  const idx = {
    station: index(wd.station, clean.ja),
    line: index(wd.line, s => s.normalize('NFKC').replace(PAREN, '')),
    operator: index(wd.operator, s => s.normalize('NFKC').replace(PAREN, '').replace(/^(株式会社|有限会社)|(株式会社|有限会社)$/g, '')),
  };

  const overrides = new Map();
  for (const line of fs.readFileSync(path.join(HERE, 'overrides.tsv'), 'utf8').split(/\r?\n/)) {
    if (!line.trim() || line.startsWith('#')) continue;
    const [kind, ja, en, hant, hans, ko] = line.split('\t');
    overrides.set(kind + '\t' + ja, { en, hant, hans, ko });
  }
  const KIND = { line: 'L', operator: 'O', rail: 'S', bus: 'S' };
  const seen = new Set();
  const out = [];
  const stats = {};
  for (const r of mdst) {
    const kind = KIND[r.kind];
    const key = kind + '\t' + r.ja + '\t' + r.en;
    if (seen.has(key)) continue;
    seen.add(key);
    const set = r.kind === 'line' ? 'line' : r.kind === 'operator' ? 'operator' : 'station';
    const core = set === 'station' ? mdstCore(r.ja) : r.ja.normalize('NFKC').replace(PAREN, '');
    const by = wd[set];
    const q = bestCandidate(idx[set].get(canon(core)), by, r.en);

    let en = null, enSrc = '', zh = null, zhSrc = '', ko = null, koSrc = '';
    if (q) {
      const e = by.en.get(q); if (e) { en = clean.en(e); enSrc = 'wd' }
      zh = zhFromWikidata(by, q, core); if (zh) zhSrc = 'wd';
      const k = by.ko.get(q); if (k) { ko = clean.ko(k); koSrc = 'wd' }
    }
    if (!en && trustedEnglish(r.ja, r.en, kind)) { en = tidyEnglish(r.en); enSrc = 'mdst' }
    if (!zh) { zh = zhFallback(core); if (zh) zhSrc = 'rule' }
    if (!ko && en) { ko = koFallback(en); if (ko) koSrc = 'rule' }
    const o = overrides.get(kind + '\t' + r.ja);
    if (o) {
      if (o.en) { en = o.en; enSrc = 'manual' }
      if (o.hant) { zh = { hant: o.hant, hans: o.hans || hkToCn(o.hant) }; zhSrc = 'manual' }
      if (o.ko) { ko = o.ko; koSrc = 'manual' }
    }
    if (zh) zh.hans = hkToCn(zh.hans);
    if (kind === 'O') {
      if (en) en = en.replace(CORP.en, '');
      if (zh) zh = { hant: zh.hant.replace(CORP.zh, ''), hans: zh.hans.replace(CORP.zh, '') };
      if (ko) ko = ko.replace(CORP.ko, '');
    }

    const s = stats[r.kind] ??= { n: 0, wd: 0, en: 0, zh: 0, ko: 0, enBad: [], zhMiss: [], koMiss: [] };
    s.n++; if (q) s.wd++; if (en) s.en++; else s.enBad.push(`${r.ja} / ${r.en}`);
    if (zh) s.zh++; else s.zhMiss.push(r.ja);
    if (ko) s.ko++; else s.koMiss.push(r.ja);
    let ruby = '';
    const kana = q && kanaOf[set].get(q);
    if (kana) {
      // Wikidata reads the full label (横浜駅 → よこはまえき, 埼京線 → さいきょうせん); MdST names often drop the suffix.
      const label = by.ja.get(q) || '';
      let reading = kana.replace(/\s+/g, '');
      if (/駅$/.test(label) && !/駅$/.test(r.ja)) reading = reading.replace(/えき$/, '');
      if (/線$/.test(label) && !/線$/.test(r.ja)) reading = reading.replace(/せん$/, '');
      ruby = align(r.ja, reading, kanjidic, furiganaDict) || '';
    }
    if (!ruby) {
      // No Wikidata kana: rebuild the reading from romaji, accepted only if every kanji confirms it.
      const romaji = [en && englishToRomaji(en), r.en && englishToRomaji(r.en)].filter(Boolean);
      ruby = alignFromRomaji(r.ja, romaji, kanjidicStrict, furiganaDict) || '';
      if (!ruby && kind === 'L' && !/線$/.test(r.ja)) {
        const withSen = alignFromRomaji(r.ja + '線', romaji, kanjidicStrict, furiganaDict);
        if (withSen?.endsWith('[線:せん]')) ruby = withSen.slice(0, -'[線:せん]'.length);
      }
    }
    if (ruby) s.ruby = (s.ruby || 0) + 1;
    out.push([kind, r.ja, r.en, en || '', zh?.hant || '', zh?.hans || '', ko || '', ruby, [q || '-', enSrc || '-', zhSrc || '-', koSrc || '-'].join(',')]);
  }

  out.sort((a, b) => a[1].localeCompare(b[1], 'ja') || a[0].localeCompare(b[0]));
  const header = '# kind(S=station/stop,L=line,O=operator)\tja\tmdst_en\ten\tzh_hant\tzh_hans\tko\truby([漢:かん] segments)\tsource(wikidata-id,en,zh,ko)  — generated by tools/names/build-names.mjs; do not edit by hand';
  fs.writeFileSync(OUT, header + '\n' + out.map(r => r.map(c => c.replace(/[\t\n]/g, ' ')).join('\t')).join('\n') + '\n');

  for (const [kind, s] of Object.entries(stats)) {
    console.log(`${kind.padEnd(8)} n=${s.n} wikidata=${s.wd} en=${s.en} zh=${s.zh} ko=${s.ko} furigana=${s.ruby || 0}`);
  }
  fs.writeFileSync(path.join(CACHE, 'gaps.txt'), Object.entries(stats).map(([k, s]) =>
    `## ${k}\n### en dropped (${s.enBad.length})\n${s.enBad.join('\n')}\n### zh missing (${s.zhMiss.length})\n${s.zhMiss.join('\n')}\n### ko missing (${s.koMiss.length})\n${s.koMiss.join('\n')}\n`).join('\n'));
  console.log('wrote', path.relative(process.cwd(), OUT), out.length, 'rows; gaps in .cache/gaps.txt');
};

main();
