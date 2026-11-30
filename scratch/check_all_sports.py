import urllib.request, json, re, base64

req = urllib.request.Request('https://api.wqxag.com/diaries.json', headers={'User-Agent': 'Mozilla/5.0', 'Referer': 'https://futbol-libre.app/'})
with urllib.request.urlopen(req, timeout=10) as resp:
    data = json.loads(resp.read().decode())
    items = data.get('data', [])

print(f'Total items: {len(items)}')
for item in items:
    attr = item.get('attributes', {})
    desc = attr.get('diary_description', '').replace('\n', ' ').strip()
    embeds = attr.get('embeds', {}).get('data', [])
    print(f'\n--- {desc} ---')
    for e in embeds:
        ename = e.get('attributes', {}).get('embed_name')
        iframe = e.get('attributes', {}).get('embed_iframe', '')
        print(f'  [{ename}] => {iframe}')
        if 'r=' in iframe:
            b64 = iframe.split('r=')[1]
            if '&' in b64: b64 = b64.split('&')[0]
            try:
                dec = base64.b64decode(b64).decode()
                print(f'     decoded: {dec}')
            except Exception as ex:
                print(f'     decode err: {ex}')
