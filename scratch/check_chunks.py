import urllib.request

url = 'https://10.ftlly.com:443/tudn/mono.m3u8?token=1658ba38de5d5e3fb3356f69f8e909df0523d9ff-5b-1796010214-1795992214'
req = urllib.request.Request(url, headers={'Referer': 'https://tvf90.com/', 'Origin': 'https://tvf90.com'})
try:
    with urllib.request.urlopen(req, timeout=5) as r:
        lines = r.read().decode('utf-8').splitlines()
        for l in lines[:10]:
            print(l)
except Exception as e:
    print('Error:', e)
