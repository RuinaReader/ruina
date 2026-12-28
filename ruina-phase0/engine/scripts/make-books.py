#!/usr/bin/env python3
"""Makes the test books: an EPUB and an FB2 with the same text. Everything in them is written for this test."""
import base64, io, os, random, sys, zipfile
from PIL import Image, ImageDraw
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True)
R = random.Random(20261228)
EN = """The lighthouse keeper counted the ships that passed before breakfast, and wrote the number into a grey notebook.
Nobody in the village could remember when the harbour had last been frozen from one side to the other.
An extraordinarily complicated arrangement of ropes and pulleys lifted the lamp to the uppermost gallery.
She had promised herself that she would not return, yet the narrow road looked friendlier than it had in autumn.
“You are late,” said the old man, without looking up from the instrument he was repairing.
The correspondence between the two geographers was interrupted by the war and continued only thirteen years later.
Rain fell on the greenhouse roof with the sound of innumerable small coins.
It was, in the opinion of the committee, an unnecessarily expensive experiment; the opinion of the neighbours was worse.
He opened the window, listened for a while, and closed it again.
The conductor announced the next station in a voice that suggested personal responsibility for its disappearance.
Underneath the floorboards they discovered a photograph, three buttons and an unfinished letter.
Most of the instructions were incomprehensible, but the illustrations were beautifully coloured.
Her grandmother maintained that thunderstorms were attracted by unwashed dishes.
The office, first floor, flat fifteen: affluent, efficient, and difficult to find.
By evening the wind had changed its direction, and the smoke of the brickworks drifted over the river.
“Is it far?” — “Not if you know the way; otherwise it is considerably farther.”""".split('\n')
RU = """Смотритель маяка пересчитывал проходящие корабли ещё до завтрака и записывал число в серую тетрадь.
Никто в деревне не мог вспомнить, когда гавань в последний раз замерзала от берега до берега.
Необыкновенно сложное устройство из канатов и блоков поднимало лампу на верхнюю галерею.
Она обещала себе не возвращаться, однако узкая дорога выглядела приветливее, чем осенью.
— Вы опоздали, — сказал старик, не отрывая взгляда от инструмента, который он чинил.
Переписка двух географов прервалась из-за войны и возобновилась только через тринадцать лет.
Дождь стучал по крыше оранжереи, словно кто-то рассыпал бесчисленные мелкие монеты.
По мнению комиссии, это был неоправданно дорогостоящий эксперимент; мнение соседей было ещё хуже.
Он открыл окно, немного послушал и снова закрыл его.
Проводник объявлял следующую станцию так, будто лично отвечал за её исчезновение.
Под половицами они обнаружили фотографию, три пуговицы и неоконченное письмо.
Большинство указаний оказались непонятными, зато иллюстрации были великолепно раскрашены.
Бабушка утверждала, что грозу привлекает немытая посуда.
К вечеру ветер переменился, и дым кирпичного завода потянулся над рекой.
«Далеко ли это?» — «Недалеко, если знаешь дорогу; иначе значительно дальше».""".split('\n')

def picture(fmt):
    im = Image.new('RGB', (900, 600), (235, 240, 245)); d = ImageDraw.Draw(im)
    for i in range(0, 900, 30): d.line([(i, 0), (900 - i, 600)], fill=(120 + i // 8, 90, 200 - i // 6), width=2)
    d.rectangle([330, 80, 570, 560], fill=(250, 250, 250), outline=(20, 20, 20), width=6)
    for k in range(4): d.rectangle([330, 80 + k * 120, 570, 140 + k * 120], fill=(200, 40, 40))
    d.ellipse([400, 20, 500, 120], fill=(255, 210, 60), outline=(20, 20, 20), width=4)
    b = io.BytesIO(); im.save(b, fmt); return b.getvalue()
PNG, JPG = picture('PNG'), picture('JPEG')

NCH, NPAR = 24, 40
def chapters():
    for c in range(1, NCH + 1):
        ru = c % 2 == 0; src = RU if ru else EN; pars = []
        for p in range(NPAR):
            s = [R.choice(src) for _ in range(R.randint(2, 6))]
            if p % 7 == 3: k = R.randrange(len(s)); s[k] = ('em', s[k])
            if p % 11 == 5: k = R.randrange(len(s)); s[k] = ('strong', s[k])
            pars.append(s)
        yield c, ru, (f'Глава {c}. Маяк' if ru else f'Chapter {c}. The Lighthouse'), pars
CH = list(chapters())
SPECIAL = 'Outside of the BMP: 😀 👍🏽 𝔘𝔫𝔦𝔠𝔬𝔡𝔢 𐍈 — end of the special paragraph.'

def run(s, tags):
    out = []
    for x in s: out.append(f'<{tags[x[0]]}>{x[1]}</{tags[x[0]]}>' if isinstance(x, tuple) else x)
    return ' '.join(out)

# EPUB
H = dict(em='i', strong='b')
z = zipfile.ZipFile(f'{OUT}/test.epub', 'w', zipfile.ZIP_DEFLATED)
def put(name, data, method=zipfile.ZIP_DEFLATED):
    i = zipfile.ZipInfo(name, (2026, 12, 28, 0, 0, 0)); i.compress_type = method; z.writestr(i, data)
put('mimetype', 'application/epub+zip', zipfile.ZIP_STORED)
put('META-INF/container.xml', '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
put('OEBPS/pic.png', PNG)
put('OEBPS/draw.svg', '<svg xmlns="http://www.w3.org/2000/svg" width="400.5" height="200.5" viewBox="0 0 400.5 200.5"><path d="M10.5 190.25 L100.75 20.5 L200.125 150.5 C230.5 180.25 300.75 10.5 390.5 100.5" fill="none" stroke="#c03020" stroke-width="7.5"/><circle cx="200.25" cy="60.5" r="35.75" fill="#3060c0" opacity="0.5"/></svg>')
put('OEBPS/style.css', 'body{margin:0} p{margin:0;text-indent:1.4em;text-align:justify} h1{text-align:center;page-break-before:always;margin:1em 0} .c{text-align:center;text-indent:0} .fn{font-size:80%}')
man, spine, nav = [], [], []
for c, ru, title, pars in CH:
    lang = 'ru' if ru else 'en'; b = [f'<h1 id="t">{title}</h1>']
    for i, s in enumerate(pars):
        t = run(s, H)
        if i == 2: t += f'<a epub:type="noteref" href="#n1">[1]</a>'
        b.append(f'<p>{t}</p>')
        if i == 8 and c in (1, 2, 9): b.append('<p class="c"><img src="pic.png" alt="picture"/></p>')
        if i == 4 and c == 1: b.append(f'<p>{SPECIAL}</p>')
        if i == 6 and c == 1: b.append('<p class="c"><img src="draw.svg" alt="drawing"/></p><p style="line-height:1.35;letter-spacing:0.05em;font-size:1.15em;margin:0.75em 0">A paragraph whose style has decimal points in it, to see what a decimal comma does.</p>')
    b.append(f'<aside epub:type="footnote" id="n1" class="fn"><p>{"Примечание: маяк построен в 1871 году." if ru else "Footnote: the lighthouse was built in 1871."}</p></aside>')
    put(f'OEBPS/c{c}.xhtml', f'<?xml version="1.0" encoding="utf-8"?><!DOCTYPE html><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="{lang}" lang="{lang}"><head><title>{title}</title><link rel="stylesheet" type="text/css" href="style.css"/></head><body>' + '\n'.join(b) + '</body></html>')
    man.append(f'<item id="c{c}" href="c{c}.xhtml" media-type="application/xhtml+xml"/>'); spine.append(f'<itemref idref="c{c}"/>')
    nav.append(f'<navPoint id="n{c}" playOrder="{c}"><navLabel><text>{title}</text></navLabel><content src="c{c}.xhtml"/></navPoint>')
put('OEBPS/toc.ncx', '<?xml version="1.0"?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><head/><docTitle><text>x</text></docTitle><navMap>' + ''.join(nav) + '</navMap></ncx>')
put('OEBPS/content.opf', '<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">phase0-test</dc:identifier><dc:title>The Lighthouse 😀 Маяк</dc:title><dc:creator>Test Author</dc:creator><dc:language>en</dc:language></metadata><manifest><item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/><item id="css" href="style.css" media-type="text/css"/><item id="svg" href="draw.svg" media-type="image/svg+xml"/><item id="pic" href="pic.png" media-type="image/png" properties="cover-image"/>' + ''.join(man) + '</manifest><spine toc="ncx">' + ''.join(spine) + '</spine></package>')
z.close()

# FB2
F = dict(em='emphasis', strong='strong')
b = ['<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink"><description><title-info><genre>prose</genre><author><first-name>Test</first-name><last-name>Author</last-name></author><book-title>The Lighthouse 😀 Маяк</book-title><coverpage><image l:href="#pic.jpg"/></coverpage><lang>en</lang></title-info><document-info><id>phase0-test-fb2</id></document-info></description><body>']
for c, ru, title, pars in CH:
    b.append(f'<section><title><p>{title}</p></title>')
    for i, s in enumerate(pars):
        t = run(s, F)
        if i == 2: t += f'<a l:href="#n{c}" type="note">[{c}]</a>'
        b.append(f'<p>{t}</p>')
        if i == 8 and c in (1, 2, 9): b.append('<image l:href="#pic.jpg"/>')
        if i == 4 and c == 1: b.append(f'<p>{SPECIAL}</p>')
    b.append('</section>')
b.append('</body><body name="notes">' + ''.join(f'<section id="n{c}"><title><p>{c}</p></title><p>{"Примечание: маяк построен в 1871 году." if ru else "Footnote: the lighthouse was built in 1871."}</p></section>' for c, ru, _, _ in CH) + '</body>')
b.append('<binary id="pic.jpg" content-type="image/jpeg">' + base64.b64encode(JPG).decode() + '</binary></FictionBook>')
open(f'{OUT}/test.fb2', 'w', encoding='utf-8').write('\n'.join(b))
