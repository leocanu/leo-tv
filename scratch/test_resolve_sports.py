import urllib.request, json, re, base64

def resolve_stream(raw_url):
    target = raw_url
    if 'r=' in target:
        b64 = target.split('r=')[1]
        if '&' in b64: b64 = b64.split('&')[0]
        try:
            target = base64.b64decode(b64).decode().strip()
        except Exception:
            pass
    print('Target after b64:', target)
    
    if 'tvf90.com' in target or 'futbollibre.ch' in target:
        m = re.search(r'stream=([a-zA-Z0-9_-]+)', target)
        if m:
            sname = m.group(1)
            # Try 5.php
            for page in ['5.php', '1.php', 'hd.php']:
                u = f'https://tvf90.com/{page}?stream={sname}'
                try:
                    req = urllib.request.Request(u, headers={
                        'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
                        'Referer': f'https://tvf90.com/1.php?stream={sname}'
                    })
                    with urllib.request.urlopen(req, timeout=5) as r:
                        html = r.read().decode('utf-8', errors='ignore')
                        m3u8 = re.findall(r'https?://[^\s"\'<>]+\.m3u8[^\s"\'<>]*', html)
                        if m3u8:
                            return m3u8[0]
                except Exception as ex:
                    print(f'Error on {page}: {ex}')
    return target

# Test on 3 matches from diaries.json
req = urllib.request.Request('https://api.wqxag.com/diaries.json', headers={'User-Agent': 'Mozilla/5.0', 'Referer': 'https://futbol-libre.app/'})
with urllib.request.urlopen(req) as resp:
    data = json.loads(resp.read().decode())
    items = data.get('data', [])

for it in items[:3]:
    attr = it.get('attributes', {})
    desc = attr.get('diary_description', '').replace('\n', ' ').strip()
    embeds = attr.get('embeds', {}).get('data', [])
    if embeds:
        iframe = embeds[0].get('attributes', {}).get('embed_iframe', '')
        print(f'\nEvent: {desc}')
        m3u8 = resolve_stream(iframe)
        print(f'Resolved m3u8: {m3u8}')
