"""Vietnamese Telex: the word a sequence of keys types (owner, 13 Dec 2026: "Telex").

  aa â · aw ă · ee ê · oo ô · ow ơ · uw ư · uow ươ · w ư · dd đ
  s sắc · f huyền · r hỏi · x ngã · j nặng · z removes the tone
  Pressing the same key again undoes it and types the letter: ass → as, aaa → aa, ddd → dd, aww → aw.

The letters and the tone are kept apart and the tone is placed again after every key, so a final consonant typed after
the tone moves it where it belongs (hoaf → hoà, then n → hoàn). Tone placement follows the classic orthography:
- a vowel carrying a mark (â ă ê ô ơ ư) takes it; in ươ, the ơ;
- otherwise, in a closed syllable (a consonant after the vowels), the last vowel; in an open one, a single vowel, the
  second of oa, oe and uy (modern orthography, as the dictionary spells: hoà, khoẻ, thuỷ), the first of other pairs (mái)
  and the middle of three (khoái);
- u after q and i after g (before another vowel) belong to the consonant: quá, già.
Shared with Telex.java and Telex.swift; contract docs/telex-vectors.json.
"""
import unicodedata

TONES = {'s': '́', 'f': '̀', 'r': '̉', 'x': '̃', 'j': '̣'}
VOWELS = set('aăâeêioôơuưy')
MARKED = set('ăâêôơư')
CIRCUMFLEX = {'a': 'â', 'e': 'ê', 'o': 'ô'}
BREVE_HORN = {'a': 'ă', 'o': 'ơ', 'u': 'ư'}


def _cased(model, letter):
    return letter.upper() if model.isupper() else letter


def _vowel_span(letters):
    """(start, end) of the syllable's vowel cluster in the lower-case letters, after qu- and gi- consonants."""
    low = [c.lower() for c in letters]
    positions = [i for i, c in enumerate(low) if c in VOWELS]
    if not positions: return None
    start = positions[0]; end = start
    while end + 1 < len(low) and low[end + 1] in VOWELS: end += 1
    if start > 0 and low[start - 1] == 'q' and low[start] == 'u' and end > start: start += 1
    elif start > 0 and low[start - 1] == 'g' and low[start] == 'i' and end > start: start += 1
    return start, end


FINALS = ('', 'c', 'ch', 'm', 'n', 'ng', 'nh', 'p', 't')


def _syllable(letters, span):
    """True when the letters after the vowel cluster are a Vietnamese final consonant (or none): only then do the vowel
    keys (aa, aw, ee, oo, ow, w) mark it, so loanwords keep their letters (alpha, adrenalin)."""
    return span is not None and ''.join(c.lower() for c in letters[span[1] + 1:]) in FINALS


INITIALS = ('', 'b', 'c', 'ch', 'd', 'đ', 'g', 'gh', 'gi', 'h', 'k', 'kh', 'l', 'm', 'n', 'ng', 'ngh', 'nh', 'p', 'ph', 'q', 'qu',
            'r', 's', 't', 'th', 'tr', 'v', 'x')


# Vietnamese vowel groups without their marks (ươ is uo, iê is ie, ...), each also valid while it is being typed.
NUCLEI = {'a', 'e', 'i', 'o', 'u', 'y', 'ai', 'ao', 'au', 'ay', 'eo', 'eu', 'ia', 'ie', 'iu', 'oa', 'oe', 'oi', 'ua', 'ue', 'ui', 'uo',
          'uy', 'ye', 'uu', 'ieu', 'oai', 'oao', 'oay', 'oeo', 'uay', 'uoi', 'uya', 'uye', 'uyu', 'uou', 'yeu'}


def _bare(text):
    return ''.join(unicodedata.normalize('NFD', c)[0] for c in text).replace('đ', 'd')


def vietnamese(letters):
    """True when the letters can still become one Vietnamese syllable: a prefix of an initial consonant, or an initial,
    one to three vowels and a prefix of a final consonant. Otherwise Telex keeps the keys as typed (loanwords)."""
    low = ''.join(c.lower() for c in letters)
    vowels = [i for i, c in enumerate(low) if c in VOWELS]
    if not vowels: return any(i.startswith(low) for i in INITIALS)
    start, end = vowels[0], vowels[0]
    while end + 1 < len(low) and low[end + 1] in VOWELS: end += 1
    head, cluster, tail = low[:start], low[start:end + 1], low[end + 1:]
    if any(c in VOWELS for c in tail): return False
    if head == 'q' and cluster.startswith('u') and len(cluster) > 1: head, cluster = 'qu', cluster[1:]
    elif head == 'g' and _bare(cluster).startswith('i') and len(cluster) > 1: head, cluster = 'gi', cluster[1:]
    if head not in INITIALS: return False
    return _bare(cluster) in NUCLEI and any(f.startswith(tail) for f in FINALS)


def tone_position(letters):
    span = _vowel_span(letters)
    if span is None: return None
    start, end = span
    low = [c.lower() for c in letters]
    cluster = list(range(start, end + 1))
    marked = [i for i in cluster if low[i] in MARKED]
    if marked:
        horn = [i for i in marked if low[i] == 'ơ']
        return horn[0] if horn else marked[-1] if len(marked) > 1 and low[marked[0]] == 'ư' else marked[0]
    if len(cluster) == 1: return start
    if end + 1 < len(low): return end            # closed syllable: the last vowel
    if len(cluster) == 3: return cluster[1]
    # Modern orthography (the dictionary's spelling): oa, oe and uy take the tone on the second vowel (hoà, khoẻ, thuỷ).
    return cluster[1] if ''.join(low[i] for i in cluster) in ('oa', 'oe', 'uy') else start


def render(letters, tone):
    text = list(letters)
    # Vietnamese writes ươ only before a final consonant or i/u; open, it is uơ (thuở, huơ).
    low = [c.lower() for c in text]
    if len(low) >= 2 and low[-2:] == ['ư', 'ơ']: text[-2] = _cased(text[-2], 'u')
    if tone:
        at = tone_position(text)
        if at is not None: text[at] = unicodedata.normalize('NFC', text[at] + TONES[tone])
    return unicodedata.normalize('NFC', ''.join(text))


def compose(keys):
    """The word the keys type; the keys as typed when they cannot form a Vietnamese syllable (alpha, adrenalin)."""
    letters, tone, undone = [], '', False
    for key in keys:
        low = key.lower()
        if low in TONES and any(c.lower() in VOWELS for c in letters):
            if tone == low: tone = ''; letters.append(key); undone = True   # the same tone again: undo it, type the letter
            else: tone = low
            continue
        if low == 'z' and tone: tone = ''; continue
        if low in CIRCUMFLEX:
            span = _vowel_span(letters)
            if not _syllable(letters, span): span = None
            # The doubled vowel marks the vowel group's last vowel only (khoeo stays khoeo; tieen → tiên).
            hit = [span[1]] if span and letters[span[1]].lower() in (low, CIRCUMFLEX[low]) else []
            if hit:
                i = hit[-1]
                if letters[i].lower() == low: letters[i] = _cased(letters[i], CIRCUMFLEX[low]); continue
                letters[i] = _cased(letters[i], low); letters.append(key); undone = True; continue   # aaa → aa
        if low == 'w':
            span = _vowel_span(letters)
            if not _syllable(letters, span): span = None
            cluster = list(range(span[0], span[1] + 1)) if span else []
            lows = [letters[i].lower() for i in cluster]
            # 1. u or ư followed by o: ươ (nguwow → người, uow → ươ).
            pair = [k for k in range(len(lows) - 1) if lows[k] in ('u', 'ư') and lows[k + 1] == 'o']
            if pair:
                k = pair[-1]; letters[cluster[k]] = _cased(letters[cluster[k]], 'ư'); letters[cluster[k + 1]] = _cased(letters[cluster[k + 1]], 'ơ'); continue
            # 2. the last unmarked a, o or u: ă, ơ, ư.
            target = [i for i in cluster if letters[i].lower() in BREVE_HORN]
            if target:
                i = target[-1]; letters[i] = _cased(letters[i], BREVE_HORN[letters[i].lower()]); continue
            # 3. w again after one it made: undo it and type w (aww → aw).
            done = [i for i in cluster if letters[i].lower() in ('ă', 'ơ', 'ư')]
            if done:
                i = done[-1]; letters[i] = _cased(letters[i], {'ă': 'a', 'ơ': 'o', 'ư': 'u'}[letters[i].lower()]); letters.append(key); undone = True; continue
            # 4. otherwise w alone is ư.
            letters.append(_cased(key, 'ư')); continue
        if low == 'd' and letters and letters[0].lower() in ('d', 'đ') and len(letters) == 1:
            if letters[0].lower() == 'd': letters[0] = _cased(letters[0], 'đ'); continue
            letters[0] = _cased(letters[0], 'd'); letters.append(key); undone = True; continue  # ddd → dd
        letters.append(key)
    return render(letters, tone) if undone or vietnamese(letters) else keys
