"""The banners as finished pictures, for animate.py and make.py."""
import re

# The drawings have the letters as strokes of a pen, because the app writes them one after another. It does that on a
# straight ribbon. On the wave the stem and the bowl of the R are not at the same height, and there was a step between them.
R = re.compile(r"M(107,47\.82) C(\S+) (\S+) (107,71\.32) M(?=109\.73,48\.04 )")


def finished(svg):
    """With the stem and the bowl of each R as one line with a corner, so that they can't come apart, however it waves."""
    def join(path):
        text, found = R.subn(r"M\4 C\3 \2 \1 L", path[0])
        return text.replace('stroke-linejoin="round"', 'stroke-linejoin="miter"') if found else text

    out = re.sub(r"<path[^>]*/>", join, svg)
    # The drawing has changed: better no picture than one with the step
    if out == svg or R.search(out) or "M107,47.82" in out or out.count('stroke-linejoin="miter"') != out.count("107,47.82 L109.73,48.04"):
        raise ValueError("The R is not where it was, change finished.py")
    return out
