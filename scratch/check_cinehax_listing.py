import urllib.request, json
url = 'https://cinehax.org/api/rest/v1/listing?kind=movie&order=recent&page=1'
req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0', 'Referer': 'https://cinehax.org/'})
with urllib.request.urlopen(req, timeout=5) as r:
    d = json.loads(r.read())
    items = d.get('items', [])
    print(f'Total items: {len(items)}')
    for it in items[:15]:
        print(f"-> {it.get('title')} ({it.get('year')})")
