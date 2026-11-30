import urllib.request, re

req = urllib.request.Request('https://tv-90.com/drm/dsports.php', headers={
    'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
    'Referer': 'https://futbol-libre.app/'
})
try:
    with urllib.request.urlopen(req, timeout=5) as r:
        html = r.read().decode('utf-8', errors='ignore')
        print('Status:', r.status, 'Len:', len(html))
        m3u8 = re.findall(r'https?://[^\s"\'<>]+\.m3u8[^\s"\'<>]*', html)
        print('m3u8:', m3u8)
        mpd = re.findall(r'https?://[^\s"\'<>]+\.mpd[^\s"\'<>]*', html)
        print('mpd:', mpd)
        print('Snippet:', html[:300].replace('\n', ' '))
except Exception as e:
    print('Error:', e)
