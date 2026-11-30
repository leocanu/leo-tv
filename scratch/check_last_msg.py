import urllib.request
import re

url = 'https://t.me/s/ToboxTechMX'
req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)'})
html = urllib.request.urlopen(req, timeout=10).read().decode('utf-8', errors='ignore')
msgs = re.findall(r'<div class="tgme_widget_message_text[^"]*"[^>]*>(.*?)</div>', html, re.DOTALL)
last_msg = msgs[-1]
clean = re.sub(r'<br\s*/?>', '\n', last_msg)
clean = re.sub(r'<[^>]+>', '', clean).strip()
print('FULL MSG 9:\n', clean)
