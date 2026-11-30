import urllib.request
import re

url = 'https://tolboxtechmx.netlify.app/'
req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)'})
try:
    html = urllib.request.urlopen(req, timeout=10).read().decode('utf-8', errors='ignore')
    print('HTML length:', len(html))
    links = re.findall(r'href=[\"\'](http[s]?://[^\"]+)[\"\']', html)
    print('Links found:', links[:20])
    for line in html.splitlines():
        if any(w in line.lower() for w in ['iptv', 'm3u', 'apk', 'downloader', 'codigo', 'código', 'app']):
            print('Line:', line.strip()[:150])
except Exception as e:
    print('Error:', e)
