import urllib.request, json

req = urllib.request.Request('https://57j4mtvcjjf7siqnnvkixb5d3i0uvjei.lambda-url.us-east-1.on.aws/?stream_id=6a024684fd4ca6a938f3a118', headers={'User-Agent': 'Mozilla/5.0'})
with urllib.request.urlopen(req) as r:
    data = json.loads(r.read().decode())
    token = data.get('access_token')

realUrl = f'https://mdstrm.com/live-stream-playlist/6a024684fd4ca6a938f3a118.m3u8?access_token={token}'
print('Real URL:', realUrl)

for ref in [None, 'https://mitelefe.com/', 'https://telefe.com/']:
    headers = {'User-Agent': 'Mozilla/5.0'}
    if ref: headers['Referer'] = ref; headers['Origin'] = ref[:-1]
    req2 = urllib.request.Request(realUrl, headers=headers)
    try:
        with urllib.request.urlopen(req2) as r2:
            print(f'Referer {ref}: OK {r2.status}')
    except urllib.error.HTTPError as e:
        print(f'Referer {ref}: HTTP {e.code}')
