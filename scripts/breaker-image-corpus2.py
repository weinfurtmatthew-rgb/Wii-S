# Extra pictures for BreakerRound6Test (MPO, EXIF thumbnails, trailers, fill bytes, a SOI inside a comment). Write them to their OWN folder (python3 -I scripts/breaker-image-corpus2.py /some/empty/dir) and point WIIS_IMAGE_CORPUS at it: BreakerRound5Test would call the trailer files "cut accepted", which a file with a second picture appended cannot avoid.
import io, os, sys, random
from PIL import Image
out = sys.argv[1]
rnd = random.Random(9)
def noise(w,h):
    im = Image.new("RGB",(w,h)); im.putdata([(rnd.randrange(256),rnd.randrange(256),rnd.randrange(256)) for _ in range(w*h)]); return im
im = noise(96,64)
# MPO: two full pictures
im.save(os.path.join(out,"x-mpo.jpg"), format="MPO", save_all=True, append_images=[noise(96,64)])
# exif with embedded thumbnail (nested SOI inside APP1)
th = io.BytesIO(); noise(16,12).save(th, "JPEG", quality=50)
b = io.BytesIO(); im.save(b,"JPEG",quality=90); jb = b.getvalue()
app1 = b"Exif\0\0" + b"II*\0\x08\0\0\0" + b"\0\0" + th.getvalue()
seg = b"\xff\xe1" + (len(app1)+2).to_bytes(2,"big") + app1
open(os.path.join(out,"x-thumb.jpg"),"wb").write(jb[:2]+seg+jb[2:])
# progressive with thumbnail
b = io.BytesIO(); im.save(b,"JPEG",quality=90,progressive=True); jb=b.getvalue()
open(os.path.join(out,"x-thumb-prog.jpg"),"wb").write(jb[:2]+seg+jb[2:])
# trailer: second jpeg appended (motion photo / ultra hdr style)
b = io.BytesIO(); im.save(b,"JPEG"); jb=b.getvalue()
open(os.path.join(out,"x-trailer-jpeg.jpg"),"wb").write(jb+jb)
open(os.path.join(out,"x-trailer-bytes.jpg"),"wb").write(jb+os.urandom(5000))
# fill bytes FF before markers
i = jb.index(b"\xff\xdb")
open(os.path.join(out,"x-fillff.jpg"),"wb").write(jb[:i]+b"\xff\xff\xff"+jb[i:])
# SOI inside COM
com = b"\xff\xfe"+(2+6).to_bytes(2,"big")+b"ab\xff\xd8cd"
open(os.path.join(out,"x-com-soi.jpg"),"wb").write(jb[:2]+com+jb[2:])
# restart w/ progressive
im.save(os.path.join(out,"x-prog-rst.jpg"),"JPEG",progressive=True,restart_marker_blocks=1)
# 12 bit / arithmetic not available. large 
noise(600,400).save(os.path.join(out,"x-big.jpg"),"JPEG",quality=95,progressive=True,optimize=True)
