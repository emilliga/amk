"""Drive AMK on the Pixel by key labels read from `uiautomator dump --windows`. Synthetic text only.

  py -3 -X utf8 amkdrive.py <command> [args]
  commands: state | alphabet <desc-substring> | clear | type <text> [--space] | strip
"""
import json, os, re, subprocess, sys, time

ADB = os.environ.get('AMK_ADB', r'C:/Users/emili/AppData/Local/Android/Sdk/platform-tools/adb.exe')
SERIAL = os.environ.get('AMK_ADB_SERIAL', 'adb-51211FDAP000QX-qqSRRA._adb-tls-connect._tcp')  # the Pixel over Wi-Fi; USB: 51211FDAP000QX
PKG = 'com.emili.adaptivekeyboard.preview'


def adb(*args, check=True):
    return subprocess.run([ADB, '-s', SERIAL, *args], capture_output=True, text=True, encoding='utf-8', check=check).stdout


def dump():
    for _ in range(3):
        out = adb('shell', 'uiautomator dump --windows /sdcard/w.xml >/dev/null 2>&1; cat /sdcard/w.xml', check=False)
        if '<node' in out: break
        time.sleep(0.8)
    nodes = []
    for m in re.finditer(r'<node ([^>]*)>', out):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(1)))
        b = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', a.get('bounds', ''))
        if not b: continue
        x0, y0, x1, y1 = map(int, b.groups())
        nodes.append({'pkg': a.get('package'), 'text': unescape(a.get('text', '')), 'desc': unescape(a.get('content-desc', '')),
                      'cx': (x0 + x1) // 2, 'cy': (y0 + y1) // 2, 'y0': y0, 'y1': y1, 'x0': x0})
    return nodes


def unescape(s):
    return (s.replace('&#10;', '\n').replace('&quot;', '"').replace('&apos;', "'").replace('&lt;', '<').replace('&gt;', '>').replace('&amp;', '&'))


def amk(nodes): return [n for n in nodes if n['pkg'] == PKG]


def keys(nodes):
    """Key nodes: below the suggestion bar."""
    a = amk(nodes); top = min((n['y0'] for n in a if n['desc'] in ('space', 'Backspace')), default=1300) - 700
    return [n for n in a if n['y0'] >= 1260 and (n['text'] or n['desc'])]


def strip(nodes):
    a = amk(nodes)
    bar = [n for n in a if 1110 <= n['y0'] < 1265 and (n['text'] or n['desc'])]
    return [(n['text'].replace('\n', ' | '), n['desc']) for n in sorted(bar, key=lambda n: n['x0'])]


def editor_text(nodes):
    texts = [n['text'] for n in nodes if n['pkg'] == 'com.google.android.keep' and n['text'] and n['text'] not in ('Título', 'Nota')]
    return texts[-1] if texts else ''


def tap(x, y): adb('shell', 'input', 'tap', str(x), str(y))


def find_key(ks, ch):
    for n in ks:
        if n['text'] == ch or n['desc'] == ch: return n
    for n in ks:
        if n['text'].lower() == ch.lower() and len(n['text']) == len(ch): return n
    return None


def type_text(text, space=False):
    nodes = dump(); ks = keys(nodes); missing = []
    for ch in text:
        k = find_key(ks, ch)
        if not k:
            missing.append(ch); continue
        tap(k['cx'], k['cy']); time.sleep(0.12)
        if any(n['desc'] == ch for n in ks if n['text'] == '') or ch in 'ˊˇˋ˙':
            pass
    if space:
        sp = next(n for n in ks if n['desc'] == 'space'); tap(sp['cx'], sp['cy'])
    time.sleep(2.0)
    nodes = dump()
    return {'typed': text, 'missing': missing, 'editor': editor_text(nodes), 'strip': strip(nodes)}


def alphabet(want):
    """Tap the alphabet key until its description no longer names `want`... the key names the NEXT alphabet; stop when the
    current layout matches: we detect by the key description of the alphabet switch."""
    seen = []
    for _ in range(9):
        ks = keys(dump())
        sw = next((n for n in ks if n['x0'] > 130 and n['x0'] < 160 and n['y0'] > 1800), None)
        cur = [n['text'] for n in ks if n['y0'] < 1420][:4]
        seen.append((sw['desc'] if sw else None, cur))
        if want(cur): return seen
        tap(sw['cx'], sw['cy']); time.sleep(0.8)
    return seen


def clear():
    adb('shell', 'input', 'keyevent', 'KEYCODE_MOVE_END')
    adb('shell', 'input', 'keyevent', *(['KEYCODE_DEL'] * 80))


if __name__ == '__main__':
    cmd = sys.argv[1]
    if cmd == 'state':
        n = dump(); print(json.dumps({'editor': editor_text(n), 'strip': strip(n), 'keys': [(k['text'], k['desc']) for k in keys(n)][:40]}, ensure_ascii=False, indent=0))
    elif cmd == 'type':
        print(json.dumps(type_text(sys.argv[2], '--space' in sys.argv), ensure_ascii=False))
    elif cmd == 'clear':
        clear()
    elif cmd == 'strip':
        print(json.dumps(strip(dump()), ensure_ascii=False))


def cycle():
    """Tap the script key around the full cycle, reporting each layout's first keys and Shift state."""
    out = []
    for _ in range(10):
        ks = keys(dump())
        sw = next((n for n in ks if n['desc'] not in ('123', 'Emojis', ',', '.', 'space', 'Enter', 'Atrás', 'Cambiar método de entrada', 'Backspace', 'Shift') and n['y0'] > 1800 and n['x0'] < 260 and n['text'] != '123'), None)
        first = [n['text'] for n in ks if n['text']][:5]
        out.append({'first': first, 'next': sw['desc'] if sw else None})
        if len(out) > 1 and first == out[0]['first']: break
        tap(sw['cx'], sw['cy']); time.sleep(0.9)
    return out

if __name__ == '__main__' and sys.argv[1] == 'cycle':
    print(json.dumps(cycle(), ensure_ascii=False, indent=0))
