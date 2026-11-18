// Hepburn romaji → Hangul per the Korean standard for Japanese (일본어 표기법), as on JR signage:
// long vowels dropped, word-initial k/t/ch unaspirated (도쿄, not 토쿄), ン → ㄴ, ッ → ㅅ.
// Returns null when the word isn't plain romanised Japanese.

const TABLE = new Map();
const same = (k, v) => TABLE.set(k, [v, v]);
const two = (k, initial, medial) => TABLE.set(k, [initial, medial]);
same('a', '아'); same('i', '이'); same('u', '우'); same('e', '에'); same('o', '오');
two('ka', '가', '카'); two('ki', '기', '키'); two('ku', '구', '쿠'); two('ke', '게', '케'); two('ko', '고', '코');
same('ga', '가'); same('gi', '기'); same('gu', '구'); same('ge', '게'); same('go', '고');
same('sa', '사'); same('shi', '시'); same('si', '시'); same('su', '스'); same('se', '세'); same('so', '소');
same('za', '자'); same('ji', '지'); same('zi', '지'); same('zu', '즈'); same('ze', '제'); same('zo', '조');
two('ta', '다', '타'); two('chi', '지', '치'); same('tsu', '쓰'); two('te', '데', '테'); two('to', '도', '토');
same('da', '다'); same('di', '지'); same('du', '즈'); same('dzu', '즈'); same('de', '데'); same('do', '도');
same('na', '나'); same('ni', '니'); same('nu', '누'); same('ne', '네'); same('no', '노');
same('ha', '하'); same('hi', '히'); same('fu', '후'); same('hu', '후'); same('he', '헤'); same('ho', '호');
same('fa', '파'); same('fi', '피'); same('fe', '페'); same('fo', '포');
same('ba', '바'); same('bi', '비'); same('bu', '부'); same('be', '베'); same('bo', '보');
same('pa', '파'); same('pi', '피'); same('pu', '푸'); same('pe', '페'); same('po', '포');
same('ma', '마'); same('mi', '미'); same('mu', '무'); same('me', '메'); same('mo', '모');
same('ya', '야'); same('yu', '유'); same('yo', '요');
same('ra', '라'); same('ri', '리'); same('ru', '루'); same('re', '레'); same('ro', '로');
same('wa', '와'); same('wo', '오'); same('vu', '부');
two('kya', '갸', '캬'); two('kyu', '규', '큐'); two('kyo', '교', '쿄');
same('gya', '갸'); same('gyu', '규'); same('gyo', '교');
same('sha', '샤'); same('shu', '슈'); same('sho', '쇼'); same('she', '셰');
same('ja', '자'); same('ju', '주'); same('jo', '조'); same('je', '제');
two('cha', '자', '차'); two('chu', '주', '추'); two('cho', '조', '초'); two('che', '제', '체');
same('nya', '냐'); same('nyu', '뉴'); same('nyo', '뇨');
same('hya', '햐'); same('hyu', '휴'); same('hyo', '효');
same('bya', '뱌'); same('byu', '뷰'); same('byo', '뵤');
same('pya', '퍄'); same('pyu', '퓨'); same('pyo', '표');
same('mya', '먀'); same('myu', '뮤'); same('myo', '묘');
same('rya', '랴'); same('ryu', '류'); same('ryo', '료');

const VOWELS = 'aiueo';
const FINAL_N = 4, FINAL_S = 19;

function addFinal(out, final) {
  if (!out.length) return;
  const c = out[out.length - 1].codePointAt(0);
  if (c >= 0xAC00 && c <= 0xD7A3 && (c - 0xAC00) % 28 === 0) out[out.length - 1] = String.fromCodePoint(c + final);
}

export function toHangul(word) {
  const w = word.normalize('NFD').replace(/\p{Mn}/gu, '').toLowerCase().replace(/'/g, '');
  if (!/^[a-z]+$/.test(w)) return null;
  const out = [];
  let i = 0;
  while (i < w.length) {
    const c = w[i], next = w[i + 1];
    if (c === 'n' && (next === undefined || (!VOWELS.includes(next) && next !== 'y'))) { addFinal(out, FINAL_N); i++; continue }
    if (c === 'm' && next && 'bmp'.includes(next)) { addFinal(out, FINAL_N); i++; continue }
    if (!VOWELS.includes(c) && next === c) { addFinal(out, FINAL_S); i++; continue }
    if (c === 't' && w.startsWith('tch', i)) { addFinal(out, FINAL_S); i++; continue }
    let key = null;
    for (const len of [3, 2, 1]) { const k = w.slice(i, i + len); if (k.length === len && TABLE.has(k)) { key = k; break } }
    if (!key) return null;
    const [initial, medial] = TABLE.get(key);
    out.push(out.length ? medial : initial);
    i += key.length;
  }
  return out.join('');
}
