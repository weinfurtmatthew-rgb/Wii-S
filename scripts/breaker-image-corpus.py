#!/usr/bin/env python3
"""Writes a corpus of pictures made by real encoders (Pillow/libjpeg/libpng/libwebp, ImageMagick, ffmpeg) into the folder given as argv[1].
BreakerRound5Test reads it when WIIS_IMAGE_CORPUS points at that folder. Usage: python3 -I breaker-image-corpus.py /some/empty/dir"""
import io, os, random, subprocess, sys
from PIL import Image, PngImagePlugin

out = sys.argv[1]
os.makedirs(out, exist_ok=True)
rnd = random.Random(5)

def noise(w, h, mode="RGB"):
    im = Image.new("RGB", (w, h))
    im.putdata([(rnd.randrange(256), rnd.randrange(256), rnd.randrange(256)) for _ in range(w * h)])
    return im.convert(mode) if mode != "RGB" else im

def save(name, im, **kw):
    im.save(os.path.join(out, name), **kw)

exif = Image.Exif(); exif[0x010F] = "Maker"; exif[0x0110] = "Model"
icc = bytes(range(256)) * 300  # not a valid profile, only bytes in an APP2 segment
for i, (w, h) in enumerate([(1, 1), (7, 5), (64, 64), (200, 120), (331, 17)]):
    im = noise(w, h)
    save(f"j{i}-base.jpg", im, quality=85)
    save(f"j{i}-opt.jpg", im, quality=70, optimize=True)
    save(f"j{i}-prog.jpg", im, quality=80, progressive=True)
    save(f"j{i}-prog-opt.jpg", im, quality=80, progressive=True, optimize=True)
    save(f"j{i}-444.jpg", im, quality=90, subsampling=0)
    save(f"j{i}-420-exif.jpg", im, quality=90, subsampling=2, exif=exif)
    save(f"j{i}-icc.jpg", im, quality=90, icc_profile=icc)
    save(f"j{i}-gray.jpg", im.convert("L"), quality=90)
    save(f"j{i}-cmyk.jpg", im.convert("CMYK"), quality=90)
    save(f"j{i}-rst.jpg", im, quality=90, restart_marker_blocks=2)
    save(f"j{i}-rstrows.jpg", im, quality=90, restart_marker_rows=1)
    save(f"j{i}-dpi.jpg", im, quality=90, dpi=(300, 300), comment=b"hello")
    save(f"p{i}.png", im)
    save(f"p{i}-opt.png", im, optimize=True)
    save(f"p{i}-rgba.png", im.convert("RGBA"))
    save(f"p{i}-pal.png", im.convert("P", palette=Image.ADAPTIVE, colors=16))
    save(f"p{i}-gray16.png", im.convert("I;16") if False else im.convert("L"))
    meta = PngImagePlugin.PngInfo(); meta.add_text("k", "v" * 3000); meta.add_itxt("i", "é" * 200)
    save(f"p{i}-text.png", im, pnginfo=meta)
    save(f"p{i}-icc.png", im, icc_profile=icc)
    save(f"w{i}-lossy.webp", im, quality=80)
    save(f"w{i}-lossless.webp", im.convert("RGBA"), lossless=True)
    save(f"w{i}-exif.webp", im, exif=exif, quality=90)
    if w > 1:
        save(f"w{i}-anim.webp", im, save_all=True, append_images=[noise(w, h), noise(w, h)], duration=50, loop=0)
        save(f"p{i}-apng.png", im, save_all=True, append_images=[noise(w, h)], duration=50)

def run(*a):
    subprocess.run(a, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

src = os.path.join(out, "_src.png"); noise(120, 80).save(src)
for name, extra in [("im-prog.jpg", ["-interlace", "JPEG", "-quality", "80"]), ("im-plane.jpg", ["-interlace", "Plane", "-quality", "60"]),
                    ("im-adam7.png", ["-interlace", "PNG"]), ("im-16.png", ["-depth", "16"]), ("im-strip.jpg", ["-strip", "-quality", "50"]),
                    ("im-sampling.jpg", ["-sampling-factor", "4:1:1"]), ("im-q100.jpg", ["-quality", "100"]), ("im.webp", ["-quality", "70"]),
                    ("im-png8.png", ["PNG8:"][:0] + ["-colors", "8"]), ("im-bmpish.gif.png", [])]:
    run("convert", src, *extra, os.path.join(out, name))
run("ffmpeg", "-y", "-loglevel", "quiet", "-i", src, "-q:v", "3", os.path.join(out, "ff-mjpeg.jpg"))
run("ffmpeg", "-y", "-loglevel", "quiet", "-i", src, os.path.join(out, "ff.webp"))
run("ffmpeg", "-y", "-loglevel", "quiet", "-i", src, os.path.join(out, "ff.png"))
os.remove(src)
print(len(os.listdir(out)), "files in", out)
