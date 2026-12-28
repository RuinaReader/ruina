#!/usr/bin/env python3
"""Writes cases.txt: the list that both sides run. lib=nosys: Android without /system/fonts (Linux ignores it)."""
V = {
 'phone1x':  'size=1080x1920 density=1',
 'phone275': 'size=1080x2400 density=2.75',
 'land1x':   'size=1920x1080 density=1',
 'land1x-onepage': 'size=1920x1080 density=1 pages=1',
 'wide2x':   'size=2560x1600 density=2 wide=1 pages=2',
 'size40':   'size=1080x2400 density=2.75 fontsize=40',
 'nostyles': 'size=1080x2400 density=2.75 styles=0',
 'legacy':   'size=1080x2400 density=2.75 dom=0 flags=0',
 'flags0':   'size=1080x2400 density=2.75 flags=0',
 'garamond': 'size=1080x2400 density=2.75 font=EB_Garamond',
 'size54':   'size=1080x2400 density=2.75 fontsize=54',
 'control-size55': 'size=1080x2400 density=2.75 fontsize=55',
}
for lib in ('nosys', 'sys'):
    for b in ('epub', 'fb2'):
        for n, o in V.items():
            print(f'{lib}-{b}-{n} lib={lib} book={b} {o}')
        print(f'{lib}-{b}-pixels lib={lib} book={b} size=1080x2400 density=2.75 pixels=0,1,2,3,4,18,19,50,120,250')
print('sys-strings lib=sys what=strings book=epub')
