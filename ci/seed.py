"""Makes a phone full of harmless test files: photos, videos, sound, documents and a pretend WhatsApp folder."""
import colorsys, io, os, random, subprocess, sys, time, zipfile
from PIL import Image, ImageDraw, ImageFilter
root = sys.argv[1]; random.seed(7); now = time.time(); DAY = 86400
def put(rel, data, days):
    p = os.path.join(root, rel); os.makedirs(os.path.dirname(p), exist_ok=True)
    if callable(data): data(p)
    else: open(p, 'wb').write(data)
    t = now - days * DAY; os.utime(p, (t, t))
def photo(seed, w=1600, h=1200, exif=None):
    r = random.Random(seed); a, b = [tuple(int(255 * c) for c in colorsys.hsv_to_rgb(r.random(), .25 + .4 * r.random(), .6 + .4 * r.random())) for _ in range(2)]
    im = Image.linear_gradient('L').resize((w, h)); im = Image.composite(Image.new('RGB', (w, h), a), Image.new('RGB', (w, h), b), im)
    d = ImageDraw.Draw(im); y = h * (.55 + .2 * r.random())
    d.polygon([(0, h), (0, y), (w * .3, y - h * .2), (w * .55, y + 20), (w * .8, y - h * .12), (w, y), (w, h)], fill=tuple(int(c * .55) for c in a))
    d.ellipse([w * .7, h * .12, w * .7 + h * .16, h * .28], fill=(255, 250, 225))
    im = im.effect_spread(3); f = io.BytesIO(); im.save(f, 'JPEG', quality=92, **({'exif': exif} if exif else {})); return f.getvalue()
def video(path_secs):
    hue, secs = path_secs
    return lambda p: subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', f'testsrc2=size=1280x720:rate=30:duration={secs}', '-f', 'lavfi', '-i', f'sine=frequency=330:duration={secs}', '-vf', f'hue=h={hue}', '-c:v', 'libx264', '-preset', 'ultrafast', '-pix_fmt', 'yuv420p', '-b:v', '3M', '-c:a', 'aac', '-shortest', p], check=True)
def docx(text):
    f = io.BytesIO()
    with zipfile.ZipFile(f, 'w') as z: z.writestr('word/document.xml', '<w:document>' + ''.join(f'<w:p><w:t>{t}</w:t></w:p>' for t in text) + '</w:document>')
    return f.getvalue()
def pdf(title):
    im = Image.new('RGB', (1240, 1754), 'white'); d = ImageDraw.Draw(im); d.rectangle([90, 90, 1150, 190], fill=(185, 0, 25))
    for i in range(22): d.rectangle([90, 260 + i * 60, 90 + random.randint(500, 1050), 285 + i * 60], fill=(205, 208, 214))
    return lambda p: im.save(p, 'PDF', pages=1, append_images=[im.filter(ImageFilter.BLUR)], save_all=True)
for i in range(46): put(f'DCIM/Camera/IMG_{2400 + i}.jpg', photo(i), [0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 5, 9, 12, 20][i] if i < 18 else 20 + i * 11)
e = Image.Exif(); e[0x0112] = 6
put('DCIM/Camera/IMG_turned.jpg', photo(99, exif=e), 0.01)
put('DCIM/Camera/VID_0001.mp4', video((0, 12)), 0.05); put('DCIM/Camera/VID_0002.mp4', video((120, 25)), 2); put('DCIM/Camera/VID_old.mp4', video((200, 30)), 200)
put('Movies/Family/eid.mp4', video((60, 8)), 400)
for i in range(6): put(f'Pictures/Screenshots/Screenshot_{i}.png', photo(200 + i, 720, 1600), 3 if i < 2 else 120 + i)
put('Pictures/copy_of_2400.jpg', open(os.path.join(root, 'DCIM/Camera/IMG_2400.jpg'), 'rb').read(), 1)           # same bytes twice
put('MyOddFolder/deep/inside/photo.webp', photo(300), 8) # not in the usual places
put('Recordings/class.wav', b'RIFF' + os.urandom(400_000), 6)
put('Download/বিদ্যুৎ বিল ডিসেম্বর.pdf', pdf('a'), 0.2); put('Documents/dolil.pdf', pdf('b'), 40)
put('Download/চাকরির আবেদন.docx', docx(['বরাবর', 'ব্যবস্থাপনা পরিচালক', 'বিষয়: সহকারী পদের জন্য আবেদন']), 1); put('Download/hisab.csv', 'মাস,আয়\nজানুয়ারি,১২০০০\n'.encode(), 1)
for i in range(4): put(f'Study/Class {i + 1}/note_{i}.pdf', pdf('n'), 10 + i)
wa = 'Android/media/com.whatsapp/WhatsApp/'
put(wa + 'Databases/msgstore.db.crypt14', os.urandom(3_000_000), 0.3)
for d in (1, 2): put(wa + f'Databases/msgstore-2026-12-{31 - d}.1.db.crypt14', os.urandom(2_500_000), d)
put(wa + 'Backups/wa.db.crypt14', os.urandom(120_000), 0.3); put(wa + 'Backups/chatsettingsbackup.db.crypt14', os.urandom(20_000), 0.3)
for i in range(9): put(wa + f'Media/WhatsApp Images/IMG-2026122{i}-WA000{i}.jpg', photo(400 + i, 1000, 1300), i)
put(wa + 'Media/WhatsApp Images/Sent/IMG-20261220-WA0100.jpg', photo(450), 4)
put(wa + 'Media/WhatsApp Video/VID-20261225-WA0001.mp4', video((90, 6)), 7)
for i in range(3): put(wa + f'Media/WhatsApp Voice Notes/202652/PTT-2026122{i}-WA000{i}.opus', os.urandom(30_000), i)
put(wa + 'Media/WhatsApp Documents/routine.pdf', pdf('r'), 3)
