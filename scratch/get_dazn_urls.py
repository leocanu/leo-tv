import urllib.request

url = "http://31.43.191.125:8080/get.php?username=vip5011768122994&password=95f89d016cbe&type=m3u_plus"
req = urllib.request.Request(url, headers={'User-Agent': 'IPTVSmartersPro'})
with urllib.request.urlopen(req, timeout=10) as r:
    chunk = r.read(150000).decode('utf-8', errors='ignore')

lines = chunk.splitlines()
for i in range(len(lines)):
    l = lines[i]
    if l.startswith('#EXTINF'):
        title = l.split(',')[-1]
        stream_url = lines[i+1] if i+1 < len(lines) else ''
        if any(k in title.upper() for k in ['DAZN LALIGA', 'DAZN F1', 'M+ LALIGA', 'COPA DEL REY']):
            print(f'{title} => {stream_url}')
