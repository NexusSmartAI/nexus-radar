# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Step 3 for videos of the player's recorder: cuts out the pictures that are most worth drawing. Radar notes in unsure.jsonl
where it was not sure (UnsureLog.java); the time in such a line is the time in the name of the video plus the time inside of
it. Without such a file, or for a fair test part, pictures are taken at regular times.
"""
import calendar
import glob
import re
import time
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from random import Random

import numpy as np
from PIL import Image

from . import strip
from .classes import BANDS, MODEL_CLASSES
from .common import Problem, by_id, need_name, parse_json, read_lines, read_text, save_picture, write_lines

LOG = "radar-unsure.jsonl"
MAX_LOG = 4 << 20
NAME = re.compile(r"[A-Za-z]{0,8}\d*_?(\d{8})_(\d{6})(?:[_-][A-Za-z0-9]+)*\.ts", re.IGNORECASE)
WHY = ("gone", "renamed", "plain")   # the most useful first
LONGEST_MS = 300_000                 # the recorder writes 3 minutes
SAME_DRIVE_MS = 300_000              # from the begin of one video to the begin of the next
AROUND_MS = (-1500, 0, 1500)         # when Radar did not know the time inside of the video
CLOSE_MS = 700                       # two moments so near show the same
SIDE_BY_SIDE = 4
STILL = 3.0                          # mean difference in grey below which nothing has moved


class NoNotes(Problem):
    """A ZIP file of the recorder without the notes of Radar."""


class Video:
    def __init__(self, path):
        m = NAME.fullmatch(path.name)
        self.path = path
        try:
            # Clock time of the player, counted as if it were UTC; no time zone of this PC gets in.
            self.start = calendar.timegm(time.strptime(m[1] + m[2], "%Y%m%d%H%M%S")) * 1000
        except (TypeError, ValueError):
            raise Problem(f"{path.name[:80]}: no date and time in the name") from None
        self.stamp = f"{m[1]}-{m[2]}"
        self.session = None


def find_videos(paths):
    """@return videos in the order of their time, each with its drive. The same video in two folders counts once."""
    files = []
    for p in map(Path, paths):
        if p.is_dir():
            files += [f for f in sorted(p.rglob("*")) if f.is_file() and NAME.fullmatch(f.name)]
        elif p.is_file():
            files.append(p)
        else:
            raise Problem(f"There is no {p}")
    out = {}
    for v in map(Video, files):
        known = out.get(v.stamp)
        if known is None or v.path.stat().st_size > known.path.stat().st_size:
            out[v.stamp] = v
    videos = sorted(out.values(), key=lambda v: v.start)
    if not videos:
        raise Problem("There are no videos with a name like N0000001_20260101_120000_3min.ts")
    first = before = videos[0]
    for v in videos:
        if v.start - before.start > SAME_DRIVE_MS:
            first = v
        v.session, before = first.stamp, v
    return videos


def log_files(names):
    """Windows gives a pattern like nexus-trial-*.zip to the program as it is."""
    out = []
    for name in map(str, names):
        found = sorted(glob.glob(name)) if any(c in name for c in "*?") else [name]
        if not found:
            raise Problem(f"There is no {name}")
        out += found
    return list(dict.fromkeys(out))


def read_logs(names):
    """@return checked lines, and the names of ZIP files without notes: each export holds them only if there were any"""
    files, lines, without = log_files(names), {}, []
    for f in files:
        try:
            lines.update({(v["at"], v["view"], v["why"], v["word"]): v for v in read_log(f)})
        except NoNotes:
            without.append(Path(f).name)
    if files and len(without) == len(files):
        raise Problem(f"None of the files has {LOG}. Radar did not run, or it was never unsure.")
    return list(lines.values()), without


def read_log(path):
    """@param path unsure.jsonl, or a ZIP file of the recorder that holds it @return checked lines"""
    path = Path(path)
    if zipfile.is_zipfile(path):
        with zipfile.ZipFile(path) as z:
            if LOG not in z.namelist():
                raise NoNotes(f"{path.name} has no {LOG}")
            if z.getinfo(LOG).file_size > MAX_LOG:
                raise Problem(f"{LOG} is too large")
            text = z.read(LOG).decode("utf-8", "replace")
    else:
        text = read_text(path, MAX_LOG)
    out, bad = [], 0
    for line in text.splitlines():
        try:
            out.append(check_line(parse_json(line, LOG)))
        except Problem:
            bad += bool(line.strip())  # The last one can be cut off when the player loses its power.
    if bad > 2 + len(out) // 10:
        raise Problem(f"{bad} lines of {path.name} cannot be read. Its form may have changed.")
    return out


def check_line(v):
    def number(x):
        return type(x) in (int, float)
    if not isinstance(v, dict):
        raise Problem("no object")
    view = str(v.get("view", "")).removeprefix("rec:")
    box, best = v.get("box"), v.get("best")
    if (not number(v.get("t")) or not number(v.get("zone")) or view not in strip.PLACES or v.get("why") not in WHY
            or v.get("word") not in MODEL_CLASSES or v.get("speed") not in BANDS
            or not isinstance(box, list) or len(box) != 4 or not all(number(b) and 0 <= b <= 1 for b in box)
            or not isinstance(best, list)):
        raise Problem("not a line of UnsureLog")
    return {"at": int(v["t"] + v["zone"] * 60_000), "exact": v.get("exact") is True, "view": view, "why": v["why"],
            "word": v["word"], "speed_band": v["speed"], "box": box}


def choose(lines, most):
    """Takes turns between the reasons, words and views, so that a hundred parked cars do not push out the one cow."""
    groups, random = {}, Random(1)
    for v in sorted(lines, key=lambda v: v["at"]):
        groups.setdefault((WHY.index(v["why"]), v["word"], v["view"]), []).append(v)
    out, queues = [], [groups[k] for k in sorted(groups)]
    while queues and len(out) < most:
        for q in list(queues):
            out.append(q.pop(random.randrange(len(q))))  # From all drives, not only from the first one.
            if not q:
                queues.remove(q)
    return out[:most]


def light(at):
    """Near the equator the sun keeps its hours. Only for the report; a garage is dark at noon too."""
    minute = at // 60_000 % 1440
    return "day" if 405 <= minute < 1065 else "dusk" if 345 <= minute < 1125 else "night"


def wanted(videos, lines, each_ms):
    """@return for each video a sorted list of (time inside, view or None for all, line or None), and lines without a video"""
    out, without = {v.stamp: [] for v in videos}, 0
    for line in lines:
        hit = False
        for shift in (0,) if line["exact"] else AROUND_MS:
            at = line["at"] + shift
            before = [v for v in videos if v.start <= at < v.start + LONGEST_MS]
            if before:
                out[before[-1].stamp].append((at - before[-1].start, line["view"], line))
                hit = True
        without += not hit
    for v in videos:
        if each_ms:
            out[v.stamp] += [(t, None, None) for t in range(each_ms // 2, LONGEST_MS, each_ms)]
        out[v.stamp].sort(key=lambda m: m[0])
    return out, without


def pictures(path, times):
    """@param times sorted, in ms @return (index of the time, time of the picture, picture as RGB); ends with the video"""
    try:
        import cv2
    except ImportError:
        raise Problem("opencv-python is not installed: pip install -r requirements.txt") from None
    video = cv2.VideoCapture(str(path))
    if not video.isOpened():
        raise Problem(f"{path.name} cannot be opened")
    try:
        n = 0
        # Every picture is read: the recorder writes whole pictures rarely, and a jump would land beside the moment.
        while n < len(times) and video.grab():
            at = video.get(cv2.CAP_PROP_POS_MSEC)
            if at < times[n]:
                continue
            ok, image = video.retrieve()
            if not ok:
                continue
            while n < len(times) and times[n] <= at:
                yield n, at, image[:, :, ::-1]
                n += 1
    finally:
        video.release()


def cut(video, moments, folder, trial, known, keep_still=False):
    """All pictures of one video. @return the new lines for crops.jsonl, and how many pictures showed nothing new"""
    out, still, last, taken, tables = [], 0, None, {}, {}
    if not moments:
        return out, still
    for n, _, image in pictures(video.path, [m[0] for m in moments]):
        at, only, line = moments[n]
        if line is None:
            small = image[::40, ::40].mean(axis=2)
            if not keep_still and last is not None and np.abs(small - last).mean() < STILL:
                still += 1
                continue
            last = small
        for view in (only,) if only else strip.PLACES:
            key = f"{trial}-{video.stamp}-{at:06d}-{view}"
            if any(abs(at - t) < CLOSE_MS for t in taken.get(view, ())):
                continue
            taken.setdefault(view, []).append(at)
            if key in known:
                continue
            part = strip.view_of(image, view)
            if view not in tables:
                tables[view] = strip.Strip(view, part.shape[1], part.shape[0])
            save_picture(Image.fromarray(tables[view](part)), folder / f"{key}.jpg")
            out.append({
                "id": key, "source": video.path.name, "view": view, "size": list(strip.LARGE), "cut": ["strip", view],
                "session": f"{trial}-{video.session}", "speed_band": line["speed_band"] if line else "unknown",
                "light": light(video.start + at), "tag": None, "video": True, "why": line["why"] if line else "regular",
                **({"word": line["word"], "mark": strip.to_strip(view, line["box"])} if line else {})})
    return out, still


def run(data, paths, logs, trial, each=0, most=500, keep_still=False):
    """@param each seconds between regular pictures, 0 for none @param keep_still also those in which nothing has moved"""
    need_name(trial)
    if not logs and not each:
        raise Problem("Give --log with the notes of Radar, or --each with a number of seconds, or both")
    if each < 0 or most < 1:
        raise Problem("--each and --most must be positive")
    videos = find_videos(paths)
    lines, empty = read_logs(logs)
    todo, without = wanted(videos, choose(lines, most), int(each * 1000))
    index = data / "crops.jsonl"
    known = by_id(read_lines(index), "crops.jsonl") if index.exists() else {}
    before, still = len(known), 0
    # Reading the videos takes the time, and OpenCV does it beside the other threads.
    with ThreadPoolExecutor(SIDE_BY_SIDE) as pool:
        for new, same in pool.map(lambda v: cut(v, todo[v.stamp], data / "crops", trial, known.keys(), keep_still), videos):
            known.update((c["id"], c) for c in new)
            still += same
            if new:
                write_lines(index, known.values())  # After each video, so that a stop in the middle loses little.
    return {"videos": len(videos), "drives": len({v.session for v in videos}), "notes_of_radar": len(lines),
            "files_without_notes": empty,
            "notes_without_video": without, "still_pictures_left_out": still, "new_pictures": len(known) - before,
            "pictures": len(known)}
