import urllib.request
import re

url = 'https://tolboxtechmx.netlify.app/revista/'
req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)'})
try:
    html = urllib.request.urlopen(req, timeout=10).read().decode('utf-8', errors='ignore')
    print('HTML length:', len(html))
    for line in html.splitlines():
        if any(w in line.lower() for w in ['href', 'download', 'codigo', 'código', 'iptv', 'm3u', 'app', 'link', 'firestick']):
            print('Line:', line.strip()[:160])
except Exception as e:
    print('Error:', e)
