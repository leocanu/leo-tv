import urllib.request
import re
import json

url = 'https://www.youtube.com/watch?v=V-7TZBFZ_nI'
req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)'})
try:
    html = urllib.request.urlopen(req, timeout=10).read().decode('utf-8', errors='ignore')
    m_title = re.search(r'<title>(.*?)</title>', html)
    print('TITLE:', m_title.group(1) if m_title else 'None')
    m_desc = re.search(r'"shortDescription":"(.*?)"', html)
    if m_desc:
        print('DESC:', m_desc.group(1).encode('utf-8').decode('unicode_escape'))
except Exception as e:
    print('ERROR:', e)
