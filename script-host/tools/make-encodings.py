"""Writes js/encodings.js from the tables of the Encoding Standard, https://encoding.spec.whatwg.org:

python3 -I tools/make-encodings.py encodings.json indexes.json > js/encodings.js
"""
import json
import os
import sys

encodings, indexes = (json.load(open(path, encoding="utf-8")) for path in sys.argv[1:3])
here = os.path.dirname(os.path.abspath(__file__))
with open(os.path.join(here, "..", "js", "base.js"), encoding="utf-8") as file:
    print(file.read().split("*/")[0] + "*/\n")

others = {"UTF-8", "UTF-16BE", "UTF-16LE"}
labels, tables = {}, {}
for group in encodings:
    for encoding in group["encodings"]:
        name = encoding["name"]
        is_table = group["heading"] == "Legacy single-byte encodings"
        if not is_table and name not in others:
            continue
        labels[name.lower()] = encoding["labels"]
        if is_table:
            # This one only differs in the order of the text, which a decoder doesn't change
            index = indexes["iso-8859-8" if name == "ISO-8859-8-I" else name.lower()]
            tables[name.lower()] = "".join(chr(code) if code is not None else "\ufffd" for code in index)

def quote(text):
    """Control characters and those that nobody can see are written as numbers."""
    return "'" + "".join(c if c.isprintable() and c not in "'\\\ufffd" and ord(c) not in range(0x590, 0x700)
                         else "\\u%04x" % ord(c) for c in text) + "'"

print("// Made by tools/make-encodings.py from the tables of https://encoding.spec.whatwg.org. The encodings that TextDecoder\n"
      "// knows with all their names, and for those with one byte for each character what 128 to 255 stand for.")
print("exports.labels = {")
for name, texts in labels.items():
    print("    %s: %s," % (quote(name), quote(" ".join(texts))))
print("};\nexports.tables = {")
for name, table in tables.items():
    print("    %s: %s," % (quote(name), quote(table)))
print("};")
