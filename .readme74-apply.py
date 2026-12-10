import sys, pathlib

readme = pathlib.Path(sys.argv[1])
block = pathlib.Path(sys.argv[2]).read_text(encoding="utf-8")

lines = readme.read_text(encoding="utf-8").splitlines(keepends=True)

start = next(i for i, l in enumerate(lines) if l.strip() == "## Current state")
end = next(i for i, l in enumerate(lines)
           if i > start and l.strip() in ("## Diagrams", "## Database schema"))

new = lines[:start] + [block.rstrip("\n") + "\n\n"] + lines[end:]
text = "".join(new)

old_intro = ("reseeds demo data on each deploy. See [Known gaps](#known-gaps) for why, "
             "now that #39 has landed.")
new_intro = ("reseeds demo data on each deploy. That is #66, and [Known gaps](#known-gaps) "
             "says why.")
if old_intro in text:
    text = text.replace(old_intro, new_intro)
else:
    print("NOTE: intro sentence not found, left alone", file=sys.stderr)

readme.write_text(text, encoding="utf-8")
print(f"replaced lines {start+1}-{end} of {len(lines)}")
