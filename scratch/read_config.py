import urllib.request
import re

url = 'https://tolboxtechmx.netlify.app/revista/javascript/config.js'
data = urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'}), timeout=5).read().decode('utf-8', errors='ignore')
print('Data len:', len(data))
# find all URLs or mentions of apps or links
urls = re.findall(r'https?://[^\s"\'<>]+', data)
print('URLs in config.js:', list(set(urls)))
for line in data.splitlines():
    if any(k in line.lower() for k in ['title', 'name', 'link', 'caption', 'text', 'url', 'iptv']):
        print(line[:140])
