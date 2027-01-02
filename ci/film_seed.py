"""Nice-looking pictures (Unsplash licence, through picsum.photos) in the same places as the test files."""
import os, subprocess, sys, urllib.request
root = sys.argv[1]
ids = [1015,1016,1018,1025,1035,1036,1039,1043,1044,1050,1055,1056,1059,1069,1074,1080,10,11,13,14,15,16,17,18,19,20,22,24,25,27,28,29,37,40,42,49,50,54,56,57,58,59,62,65,76,82,88,96,102,103,106,108,110,111,112,116,118,119,120,122,124,128,129,130]
pool = []
for i in ids:
    try:
        r = urllib.request.Request(f'https://picsum.photos/id/{i}/1600/1200', headers={'User-Agent': 'Mozilla/5.0'}); d = urllib.request.urlopen(r, timeout=40).read()
        if len(d) > 30000: pool.append(d)
    except Exception as e: print(i, e)
print('pictures', len(pool)); assert len(pool) >= 30
n = 0
for dp, _, fs in os.walk(root):
    for f in sorted(fs):
        p = os.path.join(dp, f); t = os.stat(p).st_mtime
        if f.endswith('.jpg') and 'copy_of' not in f and 'Screenshot' not in f:
            open(p, 'wb').write(pool[n % len(pool)]); n += 1
        elif f.startswith('VID') and f.endswith('.mp4') or f == 'eid.mp4':
            a = '/tmp/v.jpg'; open(a, 'wb').write(pool[(n * 7 + 3) % len(pool)]); n += 1
            subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-loop', '1', '-i', a, '-f', 'lavfi', '-i', 'anullsrc', '-t', '24', '-vf', "scale=2560:-2,zoompan=z='1+0.0006*on':d=720:x='iw/2-(iw/zoom/2)+on*0.3':y='ih/2-(ih/zoom/2)':s=1280x720:fps=30", '-c:v', 'libx264', '-preset', 'veryfast', '-pix_fmt', 'yuv420p', '-b:v', '5M', '-c:a', 'aac', '-shortest', p], check=True)
        else: continue
        os.utime(p, (t, t))
