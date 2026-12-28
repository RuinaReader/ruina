#!/usr/bin/env python3
"""Asks the kernel to forget the font files (posix_fadvise, no root needed), so that reading them is measured from the disk"""
import os, sys
n = 0
for top in sys.argv[1:]:
    for d, _, fs in os.walk(top, followlinks=True):
        for f in fs:
            try:
                fd = os.open(os.path.join(d, f), os.O_RDONLY); os.posix_fadvise(fd, 0, 0, os.POSIX_FADV_DONTNEED); os.close(fd); n += 1
            except OSError: pass
print(n, 'files dropped from the cache')
