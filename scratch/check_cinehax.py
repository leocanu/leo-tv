import urllib.request, json, urllib.parse

titles = ['Deadpool', 'Intensamente', 'Alien Romulus', 'Duna', 'Moana', 'Wicked', 'Pinguino', 'Calamar', 'Fallout', 'Shogun']
for t in titles:
    url = 'https://cinehax.org/api/rest/v1/search?q=' + urllib.parse.quote(t)
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0', 'Referer': 'https://cinehax.org/'})
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            d = json.loads(r.read())
            items = d.get('items', [])
            cand = [f"{it.get('title')} ({it.get('year')})" for it in items[:2]]
            print(f'{t}:', ', '.join(cand) if cand else 'none')
    except Exception as ex:
        print(f'{t}: Err {ex}')
