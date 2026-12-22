"""Creates tagged test music from generated sine tones. No foreign recordings.

Usage: python make-test-music.py <target folder> [--many 5000]
--many creates a large collection instead: 200 artists, 10 tracks per album, with guests,
samplers, CD folders and folder pictures.
Needs ffmpeg on the PATH and mutagen (install it in a venv outside the repository).
"""
import argparse
import base64
import random
import struct
import subprocess
import zlib
from pathlib import Path

from mutagen.flac import FLAC, Picture
from mutagen.id3 import APIC, ID3, TALB, TCON, TDRC, TIT2, TPE1, TPE2, TPOS, TRCK
from mutagen.mp4 import MP4, MP4Cover
from mutagen.oggopus import OggOpus
from mutagen.oggvorbis import OggVorbis

CODECS = {
    "mp3": ["-c:a", "libmp3lame", "-write_xing", "1"],
    "flac": ["-c:a", "flac"],
    "ogg": ["-c:a", "libvorbis"],
    "opus": ["-c:a", "libopus"],
    "m4a": ["-c:a", "aac"],
    "aac": ["-c:a", "aac", "-f", "adts"],
    "wav": ["-c:a", "pcm_s16le"],
}


def tone(path: Path) -> None:
    subprocess.run(
        ["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=440:duration=1",
         "-map_metadata", "-1", "-fflags", "+bitexact", *CODECS[path.suffix[1:]], str(path)],
        check=True,
    )


def red_png(size: int = 64) -> bytes:
    def chunk(kind: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    rows = (b"\0" + b"\xff\0\0" * size) * size
    header = struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


def picture(png: bytes) -> Picture:
    pic = Picture()
    pic.type, pic.mime, pic.data = 3, "image/png", png
    pic.width = pic.height = 64
    pic.depth = 24
    return pic


def tag(path: Path, title, artists, album, album_artist=None, track=None, disc=None, date=None, genre=None, cover=None):
    kind = path.suffix[1:]
    if kind == "mp3":
        tags = ID3()
        tags.add(TIT2(encoding=3, text=title))
        tags.add(TPE1(encoding=3, text=artists))
        tags.add(TALB(encoding=3, text=album))
        for frame, value in ((TPE2, album_artist), (TRCK, track), (TPOS, disc), (TDRC, date), (TCON, genre)):
            if value:
                tags.add(frame(encoding=3, text=value))
        if cover:
            tags.add(APIC(encoding=3, mime="image/png", type=3, desc="", data=cover))
        tags.save(path)
        return
    if kind == "m4a":
        audio = MP4(path)
        audio["\xa9nam"], audio["\xa9ART"], audio["\xa9alb"] = title, artists, album
        if album_artist:
            audio["aART"] = album_artist
        for key, value in (("trkn", track), ("disk", disc)):
            if value:
                number, _, total = value.partition("/")
                audio[key] = [(int(number), int(total or 0))]
        if date:
            audio["\xa9day"] = date
        if genre:
            audio["\xa9gen"] = genre
        if cover:
            audio["covr"] = [MP4Cover(cover, MP4Cover.FORMAT_PNG)]
        audio.save()
        return
    audio = {"flac": FLAC, "ogg": OggVorbis, "opus": OggOpus}[kind](path)
    audio["title"], audio["artist"], audio["album"] = title, artists, album
    for key, value in (("albumartist", album_artist), ("tracknumber", track), ("discnumber", disc),
                       ("date", date), ("genre", genre)):
        if value:
            audio[key] = value
    if cover:
        if kind == "flac":
            audio.add_picture(picture(cover))
        else:
            audio["metadata_block_picture"] = base64.b64encode(picture(cover).write()).decode("ascii")
    audio.save()


def base_set(target: Path) -> None:
    cover = red_png()
    for kind in ("mp3", "flac", "ogg", "opus", "m4a"):
        path = target / f"two-artists.{kind}"
        tone(path)
        tag(path, "Größe", ["Björk", "B"], "Test", album_artist="Björk", track="3/12", disc="1/2",
            date="2019-05-03", genre="Pop", cover=cover)
    tone(target / "no-tags.wav")
    tone(target / "no-tags.aac")
    (target / "empty.mp3").write_bytes(b"")
    (target / "broken.flac").write_bytes(random.Random(1).randbytes(4096))


def many(target: Path, count: int) -> None:
    kinds = ("mp3", "flac", "ogg", "opus", "m4a")
    target.mkdir(parents=True, exist_ok=True)
    tones = {}
    for kind in kinds:
        path = target / f"tone.{kind}"
        tone(path)
        tones[kind] = path.read_bytes()
        path.unlink()
    cover = red_png()
    for number in range(count):
        album, track = number // 10, number % 10 + 1
        artist = f"Artist {album % 200:03d}"
        sampler, two_discs = album % 10 == 0, album % 7 == 0
        folder = target / ("Samplers" if sampler else artist) / f"Album {album:03d}"
        in_folder = album % 3 == 0
        if two_discs:
            folder /= f"CD{(track - 1) // 5 + 1}"
        folder.mkdir(parents=True, exist_ok=True)
        if in_folder and track == 1:
            ((folder.parent if two_discs else folder) / "cover.png").write_bytes(cover)
        kind = kinds[album % len(kinds)]
        path = folder / f"{track:02d}.{kind}"
        path.write_bytes(tones[kind])
        main_artist = f"Artist {number % 200:03d}" if sampler else artist
        guest = [f"Guest {number % 50:02d}"] if track == 3 else []
        tag(path, f"Track {number:04d}", [main_artist, *guest], f"Album {album:03d}",
            album_artist=None if album % 4 else ("Various Artists" if sampler else artist),
            track=str(track), date=str(1970 + album % 50), genre="Test", cover=None if in_folder else cover)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", type=Path)
    parser.add_argument("--many", type=int, default=0)
    args = parser.parse_args()
    args.target.mkdir(parents=True, exist_ok=True)
    if args.many:
        many(args.target, args.many)
    else:
        base_set(args.target)


if __name__ == "__main__":
    main()
