// Splits a whole-name kana reading across the kanji of the name, textbook style:
//   align('桜木町', 'さくらぎちょう') → '[桜:さくら][木:ぎ][町:ちょう]'
//   align('日暮里', 'にっぽり')       → '[日暮里:にっぽり]'   (reading can't be split per kanji)
//   align('みなと元町', 'みなともとまち') → 'みなと[元:もと][町:まち]'
// Curated splits from JmdictFurigana (place names + words) win; otherwise each kanji block is split
// with KANJIDIC2 readings, and only when exactly one split exists. Anything else gets the reading
// over the whole block, which is never wrong.
import fs from 'node:fs';
import zlib from 'node:zlib';

const kata2hira = s => s.replace(/[ァ-ヶ]/g, c => String.fromCharCode(c.charCodeAt(0) - 0x60));

export function loadKanjidic(gzPath, { nanori = true } = {}) {
  const xml = zlib.gunzipSync(fs.readFileSync(gzPath)).toString('utf8');
  const map = new Map();
  for (const m of xml.matchAll(/<literal>(.)<\/literal>([\s\S]*?)<\/character>/g)) {
    const readings = new Set();
    const add = (raw, isNanori) => {
      const base = kata2hira(raw).replace(/-/g, '');
      for (const r of new Set([base.split('.')[0], base.replace('.', '')])) {
        // One-kana name readings (我 → あ) are what produce fake splits like 我[あ]孫[び]子[こ].
        if (r && !(isNanori && r.length < 2)) readings.add(r);
      }
    };
    for (const r of m[2].matchAll(/<reading r_type="ja_(?:on|kun)">([^<]+)<\/reading>/g)) add(r[1], false);
    if (nanori) for (const r of m[2].matchAll(/<nanori>([^<]+)<\/nanori>/g)) add(r[1], true);
    map.set(m[1], [...readings]);
  }
  return map;
}

// JmdictFurigana / JmnedictFurigana: text → reading → curated segments.
export function loadFuriganaDict(...jsonPaths) {
  const dict = new Map();
  for (const p of jsonPaths) {
    const entries = JSON.parse(fs.readFileSync(p, 'utf8').replace(/^﻿/, ''));
    for (const e of entries) {
      if (!/[一-鿿]/.test(e.text)) continue;
      const reading = kata2hira(e.reading);
      const enc = e.furigana.map(f => f.rt ? `[${f.ruby}:${kata2hira(f.rt)}]` : f.ruby).join('');
      if (!dict.has(e.text)) dict.set(e.text, new Map());
      if (!dict.get(e.text).has(reading)) dict.get(e.text).set(reading, enc);
    }
  }
  return dict;
}

const DAKUTEN = { か: 'が', き: 'ぎ', く: 'ぐ', け: 'げ', こ: 'ご', さ: 'ざ', し: 'じ', す: 'ず', せ: 'ぜ', そ: 'ぞ',
  た: 'だ', ち: 'ぢ', つ: 'づ', て: 'で', と: 'ど', は: 'ば', ひ: 'び', ふ: 'ぶ', へ: 'べ', ほ: 'ぼ' };
const HANDAKUTEN = { は: 'ぱ', ひ: 'ぴ', ふ: 'ぷ', へ: 'ぺ', ほ: 'ぽ' };
const YOTSUGANA = { ぢ: 'じ', づ: 'ず' };

// Sound changes inside compounds: rendaku (か→が), ぱ-row only after っ/ん (日本 → にっぽん), and
// a final つ/ち/く/き becoming っ before the next kanji.
function variants(readings, prevReading, last) {
  const out = new Set();
  const afterGeminate = prevReading && /[っん]$/.test(prevReading);
  for (const r of readings) {
    const forms = [r];
    if (prevReading && DAKUTEN[r[0]]) forms.push(DAKUTEN[r[0]] + r.slice(1));
    if (afterGeminate && HANDAKUTEN[r[0]]) forms.push(HANDAKUTEN[r[0]] + r.slice(1));
    for (const f of [...forms]) {
      if (YOTSUGANA[f[0]]) forms.push(YOTSUGANA[f[0]] + f.slice(1));
      if (!last && f.length > 1 && /[つちくき]$/.test(f)) forms.push(f.slice(0, -1) + 'っ');
    }
    for (const f of forms) out.add(f);
  }
  return [...out];
}

// Small connector kana written between kanji in place names, with the readings they take there.
const CONNECTOR = { ヶ: ['が', 'か', 'け', 'こ'], ケ: ['が', 'か', 'け'], ヵ: ['が', 'か'], ツ: ['つ', 'っ'], ッ: ['つ', 'っ'], ノ: ['の'], の: ['の'], が: ['が'], '・': [''] };
const isKanji = c => /[一-鿿㐀-䶿豈-﫿々〆]/.test(c);

function blocks(name) {
  const chars = [...name];
  const out = [];
  for (let i = 0; i < chars.length; i++) {
    const c = chars[i];
    const between = i > 0 && i < chars.length - 1 && isKanji(chars[i - 1]) && isKanji(chars[i + 1]);
    const kanjiLike = isKanji(c) || (between && c in CONNECTOR);
    const last = out[out.length - 1];
    if (last && last.kanji === kanjiLike) last.chars.push(c);
    else out.push({ kanji: kanjiLike, chars: [c] });
  }
  return out;
}

// Splits one run of kanji against its reading. Tokens are single kanji (KANJIDIC2 readings) or
// dictionary words of 2+ kanji (curated split, e.g. 百合 → [百合:ゆり]). Unique result or null.
function splitBlock(chars, reading, kd, dict, strict = false) {
  const results = new Set();
  const walk = (i, pos, acc, prev) => {
    if (results.size > 1) return;
    if (i === chars.length) { if (pos === reading.length) results.add(acc); return }
    for (let len = Math.min(4, chars.length - i); len >= 2; len--) {
      const word = chars.slice(i, i + len).join('');
      for (const [r, enc] of dict.get(word) || []) {
        if (strict && !attested(enc, kd)) continue;
        if (reading.startsWith(r, pos)) walk(i + len, pos + r.length, acc + enc, r);
      }
    }
    const c = chars[i];
    const last = i === chars.length - 1;
    const cands = c === '々' ? (prev ? variants([prev.slice(-2)], prev, last).concat(variants([prev], prev, last)) : [])
      : (c in CONNECTOR && !isKanji(c)) ? CONNECTOR[c] : variants(kd.get(c) || [], prev, last);
    for (const r of new Set(cands)) {
      if (reading.startsWith(r, pos)) walk(i + 1, pos + r.length, acc + (r ? `[${c}:${r}]` : c), r || prev);
    }
  };
  walk(0, 0, '', null);
  return results.size === 1 ? [...results][0] : null;
}

// In strict mode a curated split counts only if each kanji's reading is one KANJIDIC2 lists (sound changes allowed).
function attested(enc, kd) {
  for (const m of enc.matchAll(/\[([^:\]]+):([^\]]*)\]/g)) {
    if ([...m[1]].length !== 1) return false;
    const forms = variants(kd.get(m[1]) || [], 'x', false).concat(variants(kd.get(m[1]) || [], 'っ', false));
    if (!forms.includes(m[2])) return false;
  }
  return true;
}

const escapeRe = s => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

export function align(name, readingRaw, kd, dict, { strict = false } = {}) {
  const reading = kata2hira(readingRaw.normalize('NFKC')).replace(/[\s・･]/g, '');
  const whole = dict.get(name)?.get(reading);
  if (whole && !(strict && /\[[^:\]]{2,}:/.test(whole))) return whole;
  const bs = blocks(name);
  if (!bs.some(b => b.kanji)) return null;
  const re = new RegExp('^' + bs.map(b => b.kanji ? '(.+?)' : '(' + escapeRe(kata2hira(b.chars.join('')).replace(/[・･\s]/g, '')) + ')').join('') + '$');
  const m = reading.match(re);
  if (!m) return null;
  let out = '';
  bs.forEach((b, i) => {
    const text = b.chars.join('');
    if (!b.kanji) { out += text; return }
    const part = m[i + 1];
    let curated = dict.get(text)?.get(part);
    if (strict && curated && !attested(curated, kd)) curated = null;
    if (strict && curated && /\[[^:\]]{2,}:/.test(curated)) curated = null;
    const split = curated || splitBlock(b.chars, part, kd, dict, strict);
    out += split ?? (strict || text.includes('・') ? null : `[${text}:${part}]`);
  });
  return out.includes('null') ? null : out;
}

// ---------- romaji fallback ----------
// Hepburn → hiragana candidates. Macrons are ambiguous (ō = おう or おお, ē = えい or ええ), so every
// combination is returned and the caller keeps whichever one the kanji readings confirm.
const SYLLABLES = Object.entries({
  kya: 'きゃ', kyu: 'きゅ', kyo: 'きょ', gya: 'ぎゃ', gyu: 'ぎゅ', gyo: 'ぎょ', sha: 'しゃ', shu: 'しゅ', sho: 'しょ', she: 'しぇ',
  ja: 'じゃ', ju: 'じゅ', jo: 'じょ', je: 'じぇ', cha: 'ちゃ', chu: 'ちゅ', cho: 'ちょ', che: 'ちぇ', nya: 'にゃ', nyu: 'にゅ', nyo: 'にょ',
  hya: 'ひゃ', hyu: 'ひゅ', hyo: 'ひょ', bya: 'びゃ', byu: 'びゅ', byo: 'びょ', pya: 'ぴゃ', pyu: 'ぴゅ', pyo: 'ぴょ',
  mya: 'みゃ', myu: 'みゅ', myo: 'みょ', rya: 'りゃ', ryu: 'りゅ', ryo: 'りょ', shi: 'し', chi: 'ち', tsu: 'つ', dzu: 'づ',
  ka: 'か', ki: 'き', ku: 'く', ke: 'け', ko: 'こ', ga: 'が', gi: 'ぎ', gu: 'ぐ', ge: 'げ', go: 'ご',
  sa: 'さ', su: 'す', se: 'せ', so: 'そ', za: 'ざ', ji: 'じ', zu: 'ず', ze: 'ぜ', zo: 'ぞ',
  ta: 'た', te: 'て', to: 'と', da: 'だ', de: 'で', do: 'ど', na: 'な', ni: 'に', nu: 'ぬ', ne: 'ね', no: 'の',
  ha: 'は', hi: 'ひ', fu: 'ふ', he: 'へ', ho: 'ほ', ba: 'ば', bi: 'び', bu: 'ぶ', be: 'べ', bo: 'ぼ',
  pa: 'ぱ', pi: 'ぴ', pu: 'ぷ', pe: 'ぺ', po: 'ぽ', ma: 'ま', mi: 'み', mu: 'む', me: 'め', mo: 'も',
  ya: 'や', yu: 'ゆ', yo: 'よ', ra: 'ら', ri: 'り', ru: 'る', re: 'れ', ro: 'ろ', wa: 'わ', wo: 'を',
  a: 'あ', i: 'い', u: 'う', e: 'え', o: 'お',
}).sort((a, b) => b[0].length - a[0].length);
const LONG = { ā: ['あ'], ī: ['い'], ū: ['う'], ē: ['い', 'え'], ō: ['う', 'お'], â: ['あ'], î: ['い'], û: ['う'], ê: ['い', 'え'], ô: ['う', 'お'] };
const PLAIN = { ā: 'a', ī: 'i', ū: 'u', ē: 'e', ō: 'o', â: 'a', î: 'i', û: 'u', ê: 'e', ô: 'o' };

export function romajiToKana(romaji) {
  const w = romaji.toLowerCase().replace(/[\s\-‐'’.・]/g, '');
  // Romaji without any macrons ("Keio", "Tokyo") has usually just dropped them: allow ō/ū there.
  const unmarked = !/[āīūēōâîûêô]/.test(w);
  if (!/^[a-zāīūēōâîûêô]+$/.test(w)) return [];
  let outs = [''];
  let i = 0;
  while (i < w.length) {
    const c = w[i], next = w[i + 1];
    if (c === 'n' && (next === undefined || !/[aiueoāīūēōâîûêôy]/.test(next))) { outs = outs.map(o => o + 'ん'); i++; continue }
    if (c === 'm' && next && 'bmp'.includes(next)) { outs = outs.map(o => o + 'ん'); i++; continue }
    if (c === next && /[kstpgzdbhmrjfc]/.test(c)) { outs = outs.map(o => o + 'っ'); i++; continue }
    if (c === 't' && w.startsWith('tch', i)) { outs = outs.map(o => o + 'っ'); i++; continue }
    const tail = w.slice(i).replace(/^([a-z]*?)([āīūēōâîûêô])/, (m, a, v) => a + PLAIN[v]);
    const hit = SYLLABLES.find(([k]) => tail.startsWith(k));
    if (!hit) return [];
    const [k, kana] = hit;
    const vowelChar = w[i + k.length - 1];
    i += k.length;
    if (LONG[vowelChar]) outs = outs.flatMap(o => LONG[vowelChar].map(l => o + kana + l));
    else if (unmarked && (vowelChar === 'o' || vowelChar === 'u')) outs = outs.flatMap(o => [o + kana, o + kana + 'う']);
    else outs = outs.map(o => o + kana);
    if (outs.length > 256) return [];
  }
  return outs;
}

// Readings derived from romaji are only trusted when every kanji gets a dictionary-backed reading.
export function alignFromRomaji(name, romajiList, kd, dict) {
  for (const romaji of romajiList) {
    if (!romaji) continue;
    for (const reading of romajiToKana(romaji)) {
      const r = align(name, reading, kd, dict, { strict: true });
      if (r) return r;
    }
  }
  return null;
}

// English words Wikidata/MdST use inside otherwise-romanised line and operator names.
export function englishToRomaji(en) {
  return en
    .replace(/\bMain Line\b/gi, 'honsen').replace(/\bLine\b/gi, 'sen')
    .replace(/\bElectric Railway\b/gi, 'dentetsu').replace(/\bRailway\b/gi, 'tetsudō')
    .replace(/\bBus\b/gi, 'basu').replace(/\bStation\b/gi, 'eki');
}
