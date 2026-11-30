import urllib.request
import re

url = 'https://t.me/s/ToboxTechMX'
try:
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)'})
    html = urllib.request.urlopen(req, timeout=10).read().decode('utf-8', errors='ignore')
    print('Telegram HTML len:', len(html))
    # extract messages
    msgs = re.findall(r'<div class="tgme_widget_message_text[^"]*"[^>]*>(.*?)</div>', html, re.DOTALL)
    print(f'Found {len(msgs)} messages')
    for idx, m in enumerate(msgs[-10:]):
        clean = re.sub(r'<[^>]+>', ' ', m).strip()
        print(f'MSG {idx}: {clean[:200]}')
except Exception as e:
    print('Telegram err:', e)
