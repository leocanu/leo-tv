import urllib.request, json
for order in ['year', 'release_date', 'popular', 'views', 'recent']:
    url = f'https://cinehax.org/api/rest/v1/listing?kind=movie&order={order}&page=1'
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0', 'Referer': 'https://cinehax.org/'})
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            d = json.loads(r.read())
            items = d.get('items', [])
            years = [str(it.get('year')) for it in items[:6]]
            print(f'order={order}: {", ".join(years)}')
    except Exception as ex:
        print(f'order={order}: {ex}')
