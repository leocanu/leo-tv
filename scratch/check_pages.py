import urllib.request
import re

base = 'https://tolboxtechmx.netlify.app/revista/files/basic-html/'
for i in range(1, 15):
    url = f'{base}page{i}.html'
    try:
        req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
        html = urllib.request.urlopen(req, timeout=5).read().decode('utf-8', errors='ignore')
        print(f'--- PAGE {i} ---')
        # extract text and links
        for m in re.finditer(r'<p[^>]*>(.*?)</p>', html, re.DOTALL):
            t = re.sub(r'<[^>]+>', '', m.group(1)).strip()
            if t:
                print('  ', t)
        for m in re.finditer(r'href=[\"\']([^\"\']+)[\"\']', html):
            print('   link:', m.group(1))
    except Exception as e:
        # maybe no more pages
        break
