# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Step 1: reads the ZIP files of the recorder. A ZIP is untrusted: nothing is unpacked under a name from the ZIP,
only known kinds of files are read, and every size is counted while reading instead of believed.
"""
import re
import shutil
import stat
import struct
import zipfile
from dataclasses import dataclass
from pathlib import Path

from .classes import BANDS, LIGHTS, OTHER_TAGS, TAG_CLASSES, TAG_VIEWS
from .common import (Problem, by_id, need_name, open_picture, parse_json, parse_lines, read_lines, sha256,
                     write_bytes, write_lines)

MAX_ZIP = 2 << 30
MAX_INDEX = 32 << 20
MAX_ENTRIES = 40_000
MAX_PICTURE = 16 << 20
MAX_TEXT = 40 << 20
MAX_TOTAL = 8 << 30
MAX_PARTS = 20
KEEP_FREE = 1 << 30
# The recorder marks a picture as tagged only from 3 s (Tags.SETTLE_MS) after the last tap. It writes the line of the
# tag a little after the tap, so the first good picture may be less than 3 s younger than the line.
SURE_AFTER_MS = 2000

ZIP_NAME = re.compile(r"nexus-trial-(\d{8}-\d{4})(-report|-day1)?(?:-part(\d{1,2})of(\d{1,2}))?\.zip", re.ASCII)
# Must fit Shot.java and Look.java of the recorder. Its first format ends after -t0 or -t1.
PICTURE = re.compile(
    r"pictures/s(\d{1,8})/(\d{1,8})-(\d{1,15})-(\d{1,15})-b(\d)-([dnu])-([cv])(\d{1,6})-t([01])"
    r"(?:-p([svc])-r([ynu])-y(\d{1,3})-q(\d{1,4})"
    r"-m(?:x|(-?\d{1,3})_(-?\d{1,3})_(-?\d{1,3})_(\d{1,3})_(-1|\d{1,3})))?\.jpg", re.ASCII)
LETTERS = {"d": "day", "n": "night", "u": "unknown"}
PARTS = {"s": ("whole_screen", "not_known"), "v": ("view_360", "marked"), "c": ("camera_app", "camera_app")}
REVERSING = {"y": "yes", "n": "no", "u": "unknown"}
BLACK = 12  # Up to this brightness the recorder calls a picture black.
# Pictures that the camera test took from a camera itself: camera, clock, how many were open at once, number.
CAMERA_PICTURE = re.compile(r"camera-test-pictures/camera-([A-Za-z0-9_]{1,12})-(\d{1,15})-(\d{1,2})of-(\d{1,3})\.jpg",
                            re.ASCII)
# What Shot.line() writes for each picture, our name for it, and its kind. All of it is in the file name too.
LISTED = (("speed_band", "speed_band", str), ("light", "light", str), ("tagged", "tagged", bool), ("t", "clock", int),
          ("up", "up", int), ("changed_cells", "changed_cells", int), ("compared", "compared", str))
# Only in the newer format, under the same names in the list and here. Motion is left out when no sensor told it.
LOOK = (("part", str), ("has_360_view", str), ("reversing_app_in_front", str), ("brightness", int), ("sharpness", int),
        ("acceleration", list), ("shake", float), ("turning_deg_s", int))
TEXTS = ("pictures.jsonl", "tags.jsonl", "timeline.jsonl")
GROWING = ("tags.jsonl", "timeline.jsonl")  # Written line by line, so a loss of power can cut one off.
# Known, but of no use for the training.
NOT_NEEDED = ("trial.json", "report.json", "report.txt", "camera-form.json", "camera-tests.jsonl", "car.json",
              "speed-test.json", "player.jsonl", "diagnostics.txt",
              "radar-stats.jsonl", "radar-unsure.jsonl")  # The last one is for the step moments.
NOT_NEEDED_FOLDERS = ("360-app-pages/", "camera-test-pictures/")


@dataclass
class Found:
    """What one import has read; the pictures lie in a temporary folder."""
    pictures: dict
    cameras: dict
    texts: dict
    ignored: list
    damaged: list
    broken_lines: int = 0


def check_index(path):
    """Looks at the end of the ZIP before Python reads its whole index into memory."""
    size = path.stat().st_size
    if size > MAX_ZIP:
        raise Problem(f"{path.name} is larger than {MAX_ZIP >> 30} GB")
    with open(path, "rb") as f:
        f.seek(max(0, size - 65_600))
        tail = f.read()
    at = tail.rfind(b"PK\x05\x06")
    if at < 0 or len(tail) - at < 22:
        raise Problem(f"{path.name} is not a complete ZIP file. Copy it again from the USB stick.")
    entries, index_size = struct.unpack_from("<HL", tail, at + 10)
    if entries == 0xFFFF or index_size == 0xFFFFFFFF or b"PK\x06\x07" in tail[max(0, at - 20):at]:
        raise Problem(f"{path.name} is a ZIP64 file; the recorder does not write those")
    if entries > MAX_ENTRIES or index_size > MAX_INDEX:
        raise Problem(f"{path.name} has too many entries")


def check_entries(infos, where):
    if len(infos) > MAX_ENTRIES:
        raise Problem(f"{where} has too many entries")
    seen = set()
    for i in infos:
        # zipfile cuts a name at a NUL byte, so look at the original one.
        name = i.orig_filename
        shown = repr(name[:100])
        parts = name.split("/")
        if (not name or "\\" in name or ":" in name or "\0" in name or name.startswith("/")
                or any(p in ("", ".", "..") for p in parts)):
            raise Problem(f"{where} contains an unsafe name: {shown}")
        if name.casefold() in seen:
            raise Problem(f"{where} contains a name twice: {shown}")
        seen.add(name.casefold())
        kind = stat.S_IFMT(i.external_attr >> 16)
        if kind not in (0, stat.S_IFREG):
            raise Problem(f"{where} contains something that is not a plain file: {shown}")
        if i.flag_bits & 0x1:
            raise Problem(f"{where} contains an encrypted file: {shown}")
        if i.compress_type not in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED):
            raise Problem(f"{where} uses an unknown compression: {shown}")


def read_entry(archive, info, limit, where):
    """At most limit bytes, whatever the index says. zipfile compares the checksum at the end."""
    out = bytearray()
    try:
        with archive.open(info) as f:
            while chunk := f.read(1 << 16):
                out += chunk
                if len(out) > limit:
                    raise Problem(f"{where}: {info.filename[:100]} is larger than {limit} bytes")
    except Problem:
        raise
    except Exception as e:  # damaged data gives errors of several kinds
        raise Problem(f"{where}: {info.filename[:100]} is damaged ({type(e).__name__})") from None
    return bytes(out)


def whole_lines(text, where):
    """
    Drops lines that a loss of power has cut off. The next line may stand right behind such a piece, or behind zero
    bytes, and is kept: Store.append() begins each one with the time. Pictures after the loss belong to a new session,
    so a lost line cannot give them a wrong tag.
    @return the readable lines, and how many were broken
    """
    good, broken = [], 0
    for line in text.split("\n"):
        if not line.strip():
            continue
        try:
            parse_json(line, where)
        except Problem:
            broken += 1
            line = line[max(0, line.rfind('{"t":')):]
            try:
                parse_json(line, where)
            except Problem:
                continue
        good.append(line)
    if broken > len(good) + 1:
        raise Problem(f"{where} is not valid JSON in {broken} lines. The recorder's format may have changed.")
    return "\n".join(good), broken


def parse_name(name, trial):
    """Facts from the file name, or None when it is not a name of the recorder."""
    m = PICTURE.fullmatch(name)
    if not m:
        return None
    session, number, clock, up, band, light, grid, change, tagged = m.groups()[:9]
    band = int(band)
    facts = {
        "id": f"{trial}-s{int(session):04d}-{int(number):06d}",
        "session": f"{trial}-s{int(session):04d}",
        "clock": int(clock), "up": int(up),
        "speed_band": BANDS[band] if band < 4 else "unknown",
        "light": LETTERS[light], "tagged": tagged == "1",
        "compared": "view" if grid == "v" else "screen", "changed_cells": int(change)}
    part, reversing, brightness, sharpness, x, y, z, shake, turn = m.groups()[9:]
    if part:
        facts["part"], view = PARTS[part]
        facts["has_360_view"] = "black" if int(brightness) <= BLACK else view
        facts.update(reversing_app_in_front=REVERSING[reversing], brightness=int(brightness), sharpness=int(sharpness))
    if x:
        facts.update(acceleration=[int(v) / 2 for v in (x, y, z)], shake=int(shake) / 10)
        if int(turn) >= 0:
            facts["turning_deg_s"] = int(turn)
    return facts


def parse_camera_name(name, trial):
    """
    Facts of a picture of the camera test, or None. All of one car count as one session: they show nearly the same,
    so they must stay together in the split. Light and speed are not known.
    """
    m = CAMERA_PICTURE.fullmatch(name)
    if not m:
        return None
    camera, clock, at_once, number = m[1], int(m[2]), int(m[3]), int(m[4])
    return {"id": f"{trial}-cam{camera.lower().replace('_', '-')}-{clock}-{at_once}-{number:02d}",
            "session": f"{trial}-cameras", "camera": camera, "clock": clock, "at_once": at_once,
            "speed_band": "unknown", "light": "unknown", "front": "unknown"}


def check_parts(paths, incomplete):
    """All parts of one export, and nothing else."""
    if not paths or len(paths) > MAX_PARTS:
        raise Problem(f"Give 1 to {MAX_PARTS} ZIP files")
    exports, numbers, wanted = set(), [], set()
    for p in paths:
        m = ZIP_NAME.fullmatch(p.name)
        if not m:
            raise Problem(f"{p.name}: the recorder names its files nexus-trial-DATE-TIME[-day1][-partXofY].zip")
        if m[2] == "-report":
            raise Problem(f"{p.name} is a short report. It has no pictures to train with.")
        exports.add((m[1], m[2]))
        numbers.append(int(m[3] or 1))
        wanted.add(int(m[4] or 1))
    if len(exports) > 1 or len(wanted) > 1:
        raise Problem("These files are of several exports. Import one export at a time.")
    missing = sorted(set(range(1, min(wanted) + 1)) - set(numbers))
    if len(set(numbers)) != len(numbers) or max(numbers) > min(wanted) or min(numbers) < 1:
        raise Problem("The part numbers in the file names do not fit together")
    if missing and not incomplete:
        raise Problem(f"Parts are missing: {missing}. To go on without them, add --incomplete.")


def read_zips(paths, trial, temp):
    found = Found({}, {}, {}, [], [])
    total = 0
    for path in paths:
        check_index(path)
        try:
            archive = zipfile.ZipFile(path)
        except (zipfile.BadZipFile, OSError, ValueError, NotImplementedError) as e:
            raise Problem(f"{path.name} cannot be opened: {str(e)[:100]}") from None
        with archive:
            infos = archive.infolist()
            check_entries(infos, path.name)
            for info in infos:
                name = info.filename
                if name in TEXTS:
                    if name in found.texts:
                        raise Problem(f"{name} is in two of the files. Are they of one export?")
                    data = read_entry(archive, info, MAX_TEXT, path.name)
                    total += len(data)
                    if name in GROWING:
                        found.texts[name], broken = whole_lines(data.decode("utf-8", "replace"), name)
                        found.broken_lines += broken
                        continue
                    try:
                        found.texts[name] = data.decode("utf-8")
                    except UnicodeDecodeError:
                        raise Problem(f"{path.name}: {name} is not UTF-8 text") from None
                    continue
                is_picture = name.startswith("pictures/")
                facts = parse_name(name, trial) if is_picture else parse_camera_name(name, trial)
                if is_picture or facts:
                    if facts is None:
                        raise Problem(f"{path.name}: unknown picture name {name[:100]!r}. The recorder's format has "
                                      "changed; compare Shot.java with PICTURE in importer.py.")
                    known = found.pictures if is_picture else found.cameras
                    if facts["id"] in known:
                        raise Problem(f"{path.name}: picture {facts['id']} is there twice")
                    data = read_entry(archive, info, MAX_PICTURE, path.name)
                    total += len(data)
                    if total > MAX_TOTAL:
                        raise Problem(f"More than {MAX_TOTAL >> 30} GB of data; the recorder never saves so much")
                    try:
                        facts["size"] = list(open_picture(data, name).size)
                    except Problem:
                        found.damaged.append(name)
                        continue
                    facts["file"] = name
                    write_bytes(temp / f"{facts['id']}.jpg", data)
                    known[facts["id"]] = facts
                else:
                    # Player report, logs, pages of the 360 app: not needed here, so they are not even read.
                    found.ignored.append(name)
    return found


def need(line, key, kind, where):
    value = line.get(key)
    if not isinstance(value, kind) or kind is int and isinstance(value, bool):
        raise Problem(f"{where}: {key!r} is missing or of another kind. The recorder's format may have changed.")
    return value


def check_list(found):
    """Compares the list in the ZIP with the file names. @return how many listed pictures are not there"""
    present = {p["file"]: p for p in found.pictures.values()}
    listed = set()
    for n, line in enumerate(parse_lines(found.texts["pictures.jsonl"], "pictures.jsonl"), 1):
        where = f"pictures.jsonl, line {n}"
        name = need(line, "file", str, where)
        if name in listed:
            raise Problem(f"{where}: listed twice")
        listed.add(name)
        wanted = {ours: need(line, key, kind, where) for key, ours, kind in LISTED}
        p = present.get(name)
        if p:
            wanted.update({key: need(line, key, kind, where) for key, kind in LOOK if key in line})
        if p and (any(p.get(k) != v for k, v in wanted.items()) or any(k in p and k not in line for k, _ in LOOK)):
            raise Problem(f"{where}: the list and the file name do not say the same")
    unlisted = set(present) - listed
    if unlisted:
        raise Problem(f"{len(unlisted)} pictures are not in pictures.jsonl, for example {min(unlisted)}")
    return len(listed - set(present) - set(found.damaged))


def session_id(name, where, trial):
    if not isinstance(name, str) or not re.fullmatch(r"s\d{1,8}", name, re.ASCII):
        raise Problem(f"{where}: unknown session")
    return f"{trial}-s{int(name[1:]):04d}"


def events(text, where, trial):
    """Lines by session, in the order of the time since the player started; the clock may jump."""
    out = {}
    for n, line in enumerate(parse_lines(text, where), 1):
        session = line.get("session")
        if session is None:
            continue
        key = session_id(session, f"{where}, line {n}", trial)
        line["up"] = need(line, "up", int, f"{where}, line {n}")
        out.setdefault(key, []).append(line)
    for lines in out.values():
        lines.sort(key=lambda e: e["up"])
    return out


def last_before(lines, up):
    found = None
    for line in lines:
        if line["up"] > up:
            break
        found = line
    return found


def add_tags(found, trial):
    tags = events(found.texts.get("tags.jsonl", ""), "tags.jsonl", trial)
    for lines in tags.values():
        for line in lines:
            if not need(line, "complete", bool, "tags.jsonl"):
                continue
            what, where, light = line.get("what"), line.get("where"), line.get("light")
            if (what not in TAG_CLASSES and what not in OTHER_TAGS or where not in TAG_VIEWS
                    or light is not None and light not in LIGHTS):
                raise Problem(f"tags.jsonl has an unknown tag: {str(where)[:30]}, {str(what)[:30]}, {str(light)[:30]}")
    unclear = 0
    for p in found.pictures.values():
        if not p["tagged"]:
            continue
        line = last_before(tags.get(p["session"], []), p["up"])
        # The recorder does not write such pictures. If there are some, lines and pictures do not fit together.
        if line is None or not line["complete"] or p["up"] - line["up"] < SURE_AFTER_MS:
            unclear += 1
            continue
        p["tag"] = {"where": line["where"], "what": line["what"], "rain": line.get("rain") is True}
        if line.get("light"):
            p["light"] = line["light"]
    return unclear


def parse_area(value, where):
    """ViewArea.text() of the recorder: size of the screen, then left, top, right, bottom of the marked 360 view."""
    if value is None:
        return None
    if isinstance(value, str) and re.fullmatch(r"\d{1,5}(,\d{1,5}){5}", value, re.ASCII):
        area = [int(v) for v in value.split(",")]
        width, height, left, top, right, bottom = area
        if left < right <= width and top < bottom <= height:
            return area
    raise Problem(f"{where}: unknown form of the marked view: {str(value)[:60]!r}. The recorder's format may have changed.")


def screen_states(text, trial):
    """
    For each session what was known from which time on: app in front and marked view. The recorder appends its lines in
    the order of time. It writes the app only when it changes, so the last one also holds for a new session.
    """
    out = {}
    session, up, front, area = None, 0, None, None
    for n, line in enumerate(parse_lines(text, "timeline.jsonl"), 1):
        where = f"timeline.jsonl, line {n}"
        event, name = line.get("event"), line.get("session")
        if name is not None:
            session, up = session_id(name, where, trial), need(line, "up", int, where)
        elif event == "view_area" and session is not None and need(line, "up", int, where) >= up:
            # Marked on a page that knows no session. While nothing records, the next session tells the area again.
            up = line["up"]
        else:
            continue
        if event in ("session_start", "session_continued"):
            area = parse_area(line.get("view_area"), where)
            if line.get("usage_access") is False:
                front = None
        elif event == "in_front":
            front = line.get("what")
        elif event == "view_area":
            area = parse_area(line.get("area"), where)
        elif event == "recorder_stop":
            front = area = None
        out.setdefault(session, []).append({"up": up, "front": front, "area": area})
        if event == "recorder_stop":
            session = None
    return out


def add_screen(found, trial):
    """
    Which app was in front, as far as the recorder knew, because the 360 picture is at another place in each; and where
    the owner has marked the 360 view. In the newer format a picture with this view holds nothing else.
    @return number of pictures for each marked place
    """
    states = screen_states(found.texts.get("timeline.jsonl", ""), trial)
    marked = {}
    for p in found.pictures.values():
        state = last_before(states.get(p["session"], []), p["up"]) or {"front": None, "area": None}
        p["front"] = state["front"] if state["front"] in ("home", "camera") else "unknown"
        area = state["area"]
        if not area:
            continue
        if "part" in p:
            fits = p["part"] == "view_360" and p["size"] == [area[4] - area[2], area[5] - area[3]]
        else:
            # As in the recorder: valid only for this screen size, without meaning in a camera app that fills the screen.
            fits = area[:2] == p["size"] and p["front"] != "camera"
        if fits:
            p["view_area"] = area[2:]
            key = f"{area[0]}x{area[1]}: {area[2:]}"
            marked[key] = marked.get(key, 0) + 1
    return marked


def run(data, zips, trial, incomplete=False):
    need_name(trial)
    if len(trial) > 20:
        raise Problem("The name of the trial may have 20 letters at most")
    paths = [Path(z) for z in zips]
    for p in paths:
        if not p.is_file():
            raise Problem(f"There is no file {p}")
    check_parts(paths, incomplete)
    raw = data / "raw"
    raw.mkdir(parents=True, exist_ok=True)
    if shutil.disk_usage(raw).free < 2 * sum(p.stat().st_size for p in paths) + KEEP_FREE:
        raise Problem("Not enough free space on the disk")
    temp = raw / ".import"
    shutil.rmtree(temp, ignore_errors=True)
    temp.mkdir()
    try:
        found = read_zips(paths, trial, temp)
        if not found.pictures and not found.cameras:
            raise Problem("There is no usable picture in these files")
        missing = 0
        if "pictures.jsonl" in found.texts:
            missing = check_list(found)
        elif found.pictures and not incomplete:
            raise Problem("pictures.jsonl is missing. The recorder's format may have changed.")
        if any(p["tagged"] for p in found.pictures.values()) and "tags.jsonl" not in found.texts:
            raise Problem("There are pictures with tags, but tags.jsonl is missing. Add part 1 of the export.")
        unclear = add_tags(found, trial)
        marked = add_screen(found, trial)
        new, new_cameras = store(raw, temp, found)
    finally:
        shutil.rmtree(temp, ignore_errors=True)
    return {"pictures": len(found.pictures), "new": new, "damaged": len(found.damaged), "listed_but_missing": missing,
            "sessions": len({p["session"] for p in found.pictures.values()}), "unclear_tags": unclear,
            "broken_lines": found.broken_lines,
            "camera_pictures": count(p["camera"] for p in found.cameras.values()), "new_camera_pictures": new_cameras,
            "camera_files_not_imported": sum(n.startswith("camera-test-pictures/") for n in found.ignored),
            "files_not_needed": len(found.ignored),
            "unknown_files": [n[:100] for n in found.ignored if not known_file(n)][:10],
            "marked_views": marked, "picture_parts": count(p["part"] for p in found.pictures.values() if "part" in p)}


def known_file(name):
    return name in NOT_NEEDED or name.startswith(NOT_NEEDED_FOLDERS)


def count(values):
    out = {}
    for v in values:
        out[v] = out.get(v, 0) + 1
    return out


def store(raw, temp, found):
    """
    All or nothing for the lists; a picture with the same number must be the same picture.
    @return how many are new: of the screen, of the cameras
    """
    work = []
    for name, pictures in (("pictures", found.pictures), ("cameras", found.cameras)):
        index = raw / f"{name}.jsonl"
        known = by_id(read_lines(index), str(index)) if index.exists() else {}
        for i in pictures:
            if i in known and sha256(raw / name / f"{i}.jpg") != sha256(temp / f"{i}.jpg"):
                raise Problem(f"{i} is already there with another content. Was the app installed anew? Then this is "
                              "another trial: use another --trial name. If only pictures were deleted in the car since "
                              "the last import, begin with an empty working folder.")
        work.append((raw / name, index, known, pictures, [i for i in pictures if i not in known]))
    for folder, index, known, pictures, new in work:
        folder.mkdir(exist_ok=True)
        for i in new:
            (temp / f"{i}.jpg").replace(folder / f"{i}.jpg")
            known[i] = pictures[i]
        write_lines(index, [known[i] for i in sorted(known)])
    return tuple(len(w[-1]) for w in work)
