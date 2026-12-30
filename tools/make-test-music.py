"""Creates tagged test music from generated sine tones. No foreign recordings.

Usage: python make-test-music.py <target folder> [--many 5000 | --artists | --playlists | --gapless | --lyrics]
--many creates a large collection instead: 200 artists, 10 tracks per album, with guests,
samplers, CD folders and folder pictures.
--artists creates folders of artists with artist.jpg and artist.nfo, as other programs write them.
--playlists creates two albums with M3U files and lists as streaming services export them.
--lyrics creates one album of longer tones with lyrics of its own: next to the file, in the tag, both and none.
--gapless creates one tone cut in two in every format, to measure the seam between two titles.
Needs ffmpeg on the PATH and mutagen (install it in a venv outside the repository).
"""
import argparse
import base64
import math
import random
import struct
import subprocess
import tempfile
import wave
import zlib
from pathlib import Path
from xml.sax.saxutils import escape

from mutagen.flac import FLAC, Picture
from mutagen.id3 import APIC, ID3, TALB, TCON, TDRC, TIT2, TPE1, TPE2, TPOS, TRCK, TXXX, USLT
from mutagen.mp4 import MP4, MP4Cover, MP4FreeForm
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


def with_lyrics(path: Path, *texts: str) -> None:
    """The first text gets a description in MP3 and a second field in FLAC and Opus; M4A has room for one."""
    kind = path.suffix[1:]
    if kind == "mp3":
        tags = ID3(path)
        for number, text in enumerate(texts):
            tags.add(USLT(encoding=3, lang="deu", desc="" if number else "timed", text=text))
        tags.save(path)
    elif kind == "m4a":
        audio = MP4(path)
        audio["\xa9lyr"] = texts[0]
        audio.save()
    else:
        audio = {"flac": FLAC, "opus": OggOpus}[kind](path)
        for key, text in zip(("lyrics", "unsyncedlyrics"), texts):
            audio[key] = text
        audio.save()


def with_loudness(path: Path, track: float, album: float, track_peak: float = 0.95, album_peak: float = 0.99) -> None:
    """In dB as ReplayGain, for Opus as R128, whose aim is 5 dB lower."""
    kind = path.suffix[1:]
    if kind == "opus":
        audio = OggOpus(path)
        audio["r128_track_gain"], audio["r128_album_gain"] = str(round((track - 5) * 256)), str(round((album - 5) * 256))
        audio.save()
        return
    values = {"replaygain_track_gain": f"{track:.2f} dB", "replaygain_track_peak": f"{track_peak:.6f}",
              "replaygain_album_gain": f"{album:.2f} dB", "replaygain_album_peak": f"{album_peak:.6f}"}
    if kind == "mp3":
        tags = ID3(path)
        for key, value in values.items():
            tags.add(TXXX(encoding=3, desc=key, text=value))
        tags.save(path)
        return
    audio = {"flac": FLAC, "ogg": OggVorbis, "m4a": MP4}[kind](path)
    for key, value in values.items():
        if kind == "m4a":
            audio[f"----:com.apple.iTunes:{key}"] = MP4FreeForm(value.encode())
        else:
            audio[key] = value
    audio.save()


def base_set(target: Path) -> None:
    cover = red_png()
    for kind in ("mp3", "flac", "ogg", "opus", "m4a"):
        path = target / f"two-artists.{kind}"
        tone(path)
        tag(path, "Größe", ["Björk", "B"], "Test", album_artist="Björk", track="3/12", disc="1/2",
            date="2019-05-03", genre="Pop", cover=cover)
    for kind in ("mp3", "flac", "m4a"):
        path = target / f"two-genres.{kind}"
        tone(path)
        tag(path, f"Two genres {kind}", ["Björk"], "Genres", genre=["Rock", "Hip-Hop/Rap; Jazz"])
    for kind in ("mp3", "flac", "opus", "m4a"):
        path = target / f"lyrics.{kind}"
        tone(path)
        tag(path, f"Lyrics {kind}", ["Björk"], "Lyrics")
        with_lyrics(path, "[00:01.00]Größe\n[00:02.00]zwei", "plain")
    for kind in ("mp3", "flac", "ogg", "opus", "m4a"):
        path = target / f"loudness.{kind}"
        tone(path)
        tag(path, f"Loudness {kind}", ["Björk"], "Loudness")
        with_loudness(path, *((-1, 1) if kind == "opus" else (-7.3, -6.1)))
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


def drawing(path: Path, size: str, hue: int) -> None:
    """A colorful test pattern, so that crop and turn can be seen."""
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", f"testsrc2=size={size}:duration=1,hue=h={hue}", "-frames:v", "1", str(path)], check=True)


def info(name: str, biography: str = "", similar=(), popular=()) -> str:
    source = '<biographysource provider="Wikipedia" license="CC BY-SA 4.0">https://en.wikipedia.org/wiki/Sine_wave</biographysource>'
    return "\n".join([
        '<?xml version="1.0" encoding="UTF-8"?>', "<artist>", f"  <name>{escape(name)}</name>",
        *([f"  <biography>{escape(biography)}</biography>", f"  {source}"] if biography else []),
        *(f"  <similarartist>{escape(other)}</similarartist>" for other in similar),
        *(f"  <topsong><title>{escape(title)}</title></topsong>" for title in popular), "</artist>"])


def artists(target: Path) -> None:
    """Six artists: pictures as jpg, png and webp, one of them wide, an empty one, none. A guest and a folder without music."""
    target.mkdir(parents=True, exist_ok=True)
    sound = target / "tone.mp3"
    tone(sound)
    data = sound.read_bytes()
    sound.unlink()
    cover = red_png()
    names = ("Anna Jäger", "Bernd & Söhne", "Clara Wide", "Das sehr lange Orchester der Stadt am großen Fluss", "Empty Picture", "فرقة النهر")
    pictures = (("artist.jpg", "600x600"), ("Artist.PNG", "500x700"), ("artist.webp", "1200x500"), ("artist.jpg", "800x800"), None, None)
    text = " ".join(["A generated text about a generated voice that sings one single tone."] * 12) + "\n\nSecond paragraph."

    def track(folder: Path, number: int, title: str, by, album: str, album_artist: str, year: int):
        folder.mkdir(parents=True, exist_ok=True)
        path = folder / f"{number:02d}.mp3"
        path.write_bytes(data)
        tag(path, title, by, album, album_artist=album_artist, track=str(number), date=str(year), cover=cover)

    for index, name in enumerate(names):
        folder = target / name
        albums = 5 if index == 0 else 1
        for album in range(albums):
            for number in range(1, 7):
                guests = [names[1], "Guest Without Folder"] if index == 0 and number == 6 else []
                track(folder / f"Album {index}{album}", number, f"Tone {index}{album}{number}", [name, *guests], f"Album {index}{album}", name, 2000 + album)
        if pictures[index]:
            drawing(folder / pictures[index][0], pictures[index][1], index * 60)
    (target / names[4] / "artist.jpg").write_bytes(b"")
    (target / names[0] / "artist.nfo").write_text(
        info(names[0], text, [names[2], "Not In The Library", names[1], names[5]], [f"Tone 0{n % 5}{n % 6 + 1} (Remastered)" for n in range(12)] + ["Missing"]), "utf-8")
    (target / names[1] / "artist.nfo").write_text(info(names[1], "Short text."), "utf-8")
    (target / names[2] / "artist.nfo").write_text("<artist><name>Cut off", "utf-8")
    for number, name in enumerate(names[:3], 1):
        track(target / "Together", number, f"Shared {number}", [name], "Together", "Various Artists", 2010)
    without = target / "No Music"
    without.mkdir(exist_ok=True)
    drawing(without / "artist.jpg", "300x300", 90)


def lyrics(target: Path) -> None:
    """Each title is a minute long. Titles 1 and 2 also differ by 12 dB and say so."""
    folder = target / "Die Generatoren" / "Mitlesen"
    folder.mkdir(parents=True, exist_ok=True)

    def timed(name: str, last: int = 60) -> str:
        words = ("Ein Ton geht auf die Reise", "und kommt nicht weit", "", "er summt auf seine Weise", "die ganze lange Zeit")
        return "\n".join(["[ti:" + name + "]"] + [f"[00:{second:02d}.00]{words[second // 4 % 5]}" for second in range(0, last, 4)])

    arabic = "\n".join(f"[00:{second:02d}.00]{'النغمة تسافر بعيدا' if second % 8 else 'ثم تعود إلى البيت'}" for second in range(0, 60, 4))
    plain = "Ohne Zeiten steht hier ein Text.\nEr hat zwei Strophen.\n\nDas ist die zweite,\nund sie ist kurz."
    titles = (("Datei daneben", timed("Datei daneben"), None), ("Im Tag", None, timed("Im Tag")), ("Beides", plain, timed("Beides")),
              ("Ohne Zeiten", None, plain), ("Ohne Text", None, None), ("Arabisch", arabic, None))
    for number, (title, beside, inside) in enumerate(titles, 1):
        path = folder / f"{number:02d} - {title}.mp3"
        volume = 0.25 if number == 2 else 1
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", f"sine=frequency={330 + 40 * number}:duration=60",
                        "-af", f"volume={volume}", "-map_metadata", "-1", *CODECS["mp3"], str(path)], check=True)
        tag(path, title, ["Die Generatoren"], "Mitlesen", album_artist="Die Generatoren", track=str(number), date="2026", genre="Test", cover=red_png())
        if inside:
            with_lyrics(path, inside)
        if beside:
            path.with_suffix(".lrc").write_text(beside + "\n", "utf-8")
        if number < 3:
            with_loudness(path, -12 if number == 1 else 0, -6, track_peak=0.5 * volume)


def playlists(target: Path) -> None:
    """Two albums, each with an M3U of its tracks, one list with gaps, a hidden one, and in "Import" files for the import."""
    lists = target / "Import"
    lists.mkdir(parents=True, exist_ok=True)
    sound = target / "tone.mp3"
    tone(sound)
    data = sound.read_bytes()
    sound.unlink()
    band = "Die Generatoren"
    songs = []
    for album, count, ending in (("Erstes Summen", 13, "m3u"), ("Zweites Summen", 16, "m3u8")):
        folder = target / band / album
        folder.mkdir(parents=True, exist_ok=True)
        lines = ["#EXTM3U"]
        for number in range(1, count + 1):
            title = f"{album.split()[0][:-2]}lied {number:02d}"
            path = folder / f"{number:02d} - {title}.mp3"
            path.write_bytes(data)
            tag(path, title, [band], album, album_artist=band, track=str(number), date="2017", cover=red_png())
            lines += [f"#EXTINF:1,{band} - {title}", path.name]
            songs.append((title, album))
        (folder / f"{album}.{ending}").write_text("\n".join(lines) + "\n", "utf-8")
    first = f"{band}/Erstes Summen/01 - {songs[0][0]}.mp3"
    (target / "Mit Lücken.m3u").write_text(f"#EXTM3U\n#EXTINF:1,{band} - {songs[0][0]}\n{first}\n#EXTINF:200,Niemand - Fehlt\nD:\\Musik\\Fehlt.mp3\n", "utf-8")
    (target / "._Mit Lücken.m3u").write_bytes(b"\0\5\x16\7 not a playlist")
    gaps = [("Not In The Library", "Nowhere"), ("Erstlied 01 - Live", "Erstes Summen")]
    chosen = songs[2:6] + gaps
    rows = ["Track name,Artist name,Album,Playlist name,Type,ISRC,Spotify - id"]
    rows += [f'"{title}","{band}","{album}","Sommer","Playlist","",""' for title, album in chosen]
    (lists / "one list.csv").write_text("\ufeff" + "\r\n".join(rows) + "\r\n", "utf-8")
    rows += [f'"{title}","{band}","{album}","Herbst","Playlist","",""' for title, album in songs[20:23]]
    rows += ['"Nothing","Nobody","","Winter","Playlist","",""']
    (lists / "three lists.csv").write_text("\ufeff" + "\r\n".join(rows) + "\r\n", "utf-8")
    rows = ['"Track URI","Track Name","Album Name","Artist Name(s)","Track Duration (ms)"']
    rows += [f'"x:track:{i}","{title}","{album}","{band}","1000"' for i, (title, album) in enumerate(songs[6:9])]
    (lists / "exportify.csv").write_text("\n".join(rows) + "\n", "utf-8")
    (lists / "lines.txt").write_text("\n".join(f"{band} - {title}" for title, _ in chosen) + "\n", "utf-8")


GAPLESS_SECONDS = 3
GAPLESS_CUT = 66_283


def gapless(target: Path) -> None:
    """A tone that goes on from part 1 to part 2. Neither its period nor the frames of the codecs fit the cut."""
    def write(path: Path, samples: list[int], rate: int) -> None:
        with wave.open(str(path), "wb") as out:
            out.setparams((2, 2, rate, 0, "NONE", ""))
            out.writeframes(b"".join(struct.pack("<hh", value, value) for value in samples))

    with tempfile.TemporaryDirectory() as temp:
        for ending in ("flac", "wav", "mp3", "m4a", "ogg", "opus"):
            rate = 48_000 if ending == "opus" else 44_100
            tone = [round(16_384 * math.sin(2 * math.pi * 441.3 * i / rate)) for i in range(GAPLESS_SECONDS * rate)]
            for number, part in enumerate((tone[:GAPLESS_CUT], tone[GAPLESS_CUT:]), 1):
                path = target / f"part-{number}.{ending}"
                if ending == "wav":
                    write(path, part, rate)
                    continue
                source = Path(temp) / "part.wav"
                write(source, part, rate)
                subprocess.run(
                    ["ffmpeg", "-y", "-loglevel", "error", "-i", str(source), "-map_metadata", "-1",
                     "-fflags", "+bitexact", "-b:a", "192k", *CODECS[ending], str(path)],
                    check=True,
                )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", type=Path)
    parser.add_argument("--many", type=int, default=0)
    parser.add_argument("--artists", action="store_true")
    parser.add_argument("--playlists", action="store_true")
    parser.add_argument("--gapless", action="store_true")
    parser.add_argument("--lyrics", action="store_true")
    args = parser.parse_args()
    args.target.mkdir(parents=True, exist_ok=True)
    if args.many:
        many(args.target, args.many)
    elif args.artists:
        artists(args.target)
    elif args.playlists:
        playlists(args.target)
    elif args.lyrics:
        lyrics(args.target)
    elif args.gapless:
        gapless(args.target)
    else:
        base_set(args.target)


if __name__ == "__main__":
    main()
