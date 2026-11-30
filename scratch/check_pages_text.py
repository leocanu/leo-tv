import urllib.request
import re

base = 'https://tolboxtechmx.netlify.app/revista/files/basic-html/'
for p in range(1, 10):
    try:
        url = f'{base}page{p}.html'
        req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
        html = urllib.request.urlopen(req, timeout=5).read().decode('utf-8', errors='ignore')
        # find spans and divs
        texts = re.findall(r'>([^<]{3,100})<', html)
        clean = [t.strip() for t in texts if t.strip() and not t.strip().startswith('&')]
        print(f'=== PAGE {p} ===')
        print(' '.join(clean[:30]))
    except Exception as e:
        print(f'Page {p} err: {e}')
