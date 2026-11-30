import urllib.request

url = 'https://10.ftlly.com:443/tudn/mono.m3u8?token=1658ba38de5d5e3fb3356f69f8e909df0523d9ff-5b-1796010214-1795992214'

headers_variants = [
    {},
    {'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36'},
    {'User-Agent': 'Mozilla/5.0', 'Referer': 'https://tvf90.com/'},
    {'User-Agent': 'Mozilla/5.0', 'Referer': 'https://tvf90.com/5.php?stream=tudn'},
    {'User-Agent': 'Mozilla/5.0', 'Referer': 'https://tvf90.com/', 'Origin': 'https://tvf90.com'},
]

for hdrs in headers_variants:
    req = urllib.request.Request(url, headers=hdrs)
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            content = r.read().decode('utf-8', errors='ignore')
            print('SUCCESS with hdrs:', hdrs, 'Status:', r.status, 'Lines:', len(content.splitlines()))
            break
    except urllib.error.HTTPError as e:
        print('HTTP ERROR', e.code, 'with hdrs:', hdrs)
    except Exception as e:
        print('OTHER ERROR', e, 'with hdrs:', hdrs)
