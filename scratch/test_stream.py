import urllib.request, re, base64

raw = '/embed/eventos.html?r=aHR0cHM6Ly90dmY5MC5jb20vMy5waHA/c3RyZWFtPXR1ZG4='
b64 = raw.split('r=')[1]
target = base64.b64decode(b64).decode()
print('Target:', target)

m = re.search(r'stream=([a-zA-Z0-9_-]+)', target)
if m:
    stream_name = m.group(1)
    for endpoint in [f'https://tvf90.com/1.php?stream={stream_name}', f'https://tvf90.com/5.php?stream={stream_name}']:
        req = urllib.request.Request(endpoint, headers={
            'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
            'Referer': 'https://futbol-libre.app/'
        })
        try:
            with urllib.request.urlopen(req, timeout=10) as r:
                html = r.read().decode('utf-8', errors='ignore')
                print(f'{endpoint} status:', r.status, 'Length:', len(html))
                m3u8 = re.findall(r'https?://[^\s"\'<>]+\.m3u8[^\s"\'<>]*', html)
                print('Found m3u8:', m3u8)
                iframes = re.findall(r'<iframe[^>]+src=["\']([^"\']+)["\']', html)
                print('Found iframes:', iframes)
                # print first 500 chars
                print('Snippet:', html[:300].replace('\n', ' '))
        except Exception as e:
            print(f'{endpoint} error:', e)
