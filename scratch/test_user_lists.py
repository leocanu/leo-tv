import urllib.request, re

lists = [
    ("VIP Espana & Deportes", "http://31.43.191.125:8080/get.php?username=vip5011768122994&password=95f89d016cbe&type=m3u_plus"),
    ("El Matematico Deportes", "http://elmatematicoeseljotodejc.neospaxy.top:8080/get.php?username=7741782596139&password=10b6962e94db&type=m3u_plus"),
    ("Dejate de Mamadas", "http://dejatedemamadas.neospaxy.top:8080/get.php?username=2071731269309618&password=53fe1f9c7510&type=m3u_plus"),
    ("SuperX Latino Conmebol", "http://superxlatino.com:8880/get.php?username=IptvLobito&password=wfvsRxSPThXr&type=m3u_plus"),
    ("BirdKick Deportes & PPV", "http://birdkick.xyz:83/get.php?username=Cathyscare53&password=0791425368&type=m3u_plus&output=mpegts")
]

for name, url in lists:
    req = urllib.request.Request(url, headers={'User-Agent': 'IPTVSmartersPro'})
    try:
        with urllib.request.urlopen(req, timeout=8) as r:
            # read first 50KB to check channels
            chunk = r.read(50000).decode('utf-8', errors='ignore')
            lines = chunk.splitlines()
            channel_count = len([l for l in lines if l.startswith('#EXTINF')])
            print(f'{name}: OK (sample channels found: {channel_count})')
            # print first 3 channel names
            for l in lines[:30]:
                if l.startswith('#EXTINF'):
                    print('  ', l.split(',')[-1])
    except Exception as e:
        print(f'{name}: ERROR {e}')
