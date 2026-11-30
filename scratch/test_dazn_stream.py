import urllib.request

url = 'http://31.43.191.125:8080/vip5011768122994/95f89d016cbe/243'
req = urllib.request.Request(url, headers={'User-Agent': 'IPTVSmartersPro'})
try:
    with urllib.request.urlopen(req, timeout=5) as r:
        print('Status:', r.status, 'Content-Type:', r.headers.get('content-type'))
        sample = r.read(1024)
        print('Read bytes:', len(sample))
except Exception as e:
    print('Error:', e)
