import urllib.request

urls = [
    ("superx", "http://superxlatino.com:8880/get.php?username=IptvLobito&password=wfvsRxSPThXr&type=m3u_plus"),
    ("birdkick", "http://birdkick.xyz:83/get.php?username=Cathyscare53&password=0791425368&type=m3u_plus&output=mpegts")
]

for tag, u in urls:
    print(f"\n=== {tag} ===")
    req = urllib.request.Request(u, headers={'User-Agent': 'IPTVSmartersPro'})
    with urllib.request.urlopen(req, timeout=10) as r:
        chunk = r.read(150000).decode('utf-8', errors='ignore')
    lines = chunk.splitlines()
    found = 0
    for i in range(len(lines)):
        l = lines[i]
        if l.startswith('#EXTINF'):
            t = l.split(',')[-1]
            s = lines[i+1] if i+1 < len(lines) else ''
            print(f'  {t} => {s}')
            found += 1
            if found >= 8: break
