# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Lanes are lines, not boxes, so they are a small task of their own: drawn on the front and rear strips into data/lanes, one
text file per picture, one line each: kind, then x y x y ... as shares from near to far. An empty file means: looked at, no
line. No model learns them yet; first they measure whether a way of finding lanes is right.
"""
import math

from .common import Problem, by_id, read_lines, read_text, write_text

KINDS = ("dashed", "solid", "double", "edge")   # edge: the end of the road where nothing is painted
VIEWS = ("front", "rear")
MOST = 12


def parse(text, where):
    """@return list of (kind, [(x, y), ...])"""
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        if not line.strip():
            continue
        kind, *numbers = line.split()
        at = f"{where}, line {n}"
        if kind not in KINDS:
            raise Problem(f"{at}: the kind must be one of {', '.join(KINDS)}")
        try:
            values = [float(v) for v in numbers]
        except ValueError:
            raise Problem(f"{at}: not a number") from None
        if len(values) < 4 or len(values) % 2 or not all(math.isfinite(v) and 0 <= v <= 1 for v in values):
            raise Problem(f"{at}: at least two points x y from 0 to 1 are needed")
        out.append((kind, list(zip(values[::2], values[1::2]))))
    if len(out) > MOST:
        raise Problem(f"{where}: more than {MOST} lines")
    return out


def text_of(lines):
    return "".join(f"{kind} {' '.join(f'{x:.5f} {y:.5f}' for x, y in points)}\n" for kind, points in lines)


class Pen:
    """What a person has drawn on one picture. No window in here, so it can be tested."""

    def __init__(self, lines=()):
        self.lines = list(lines)
        self.points = []
        self.kind = KINDS[0]

    def click(self, x, y):
        self.points.append((min(1.0, max(0.0, x)), min(1.0, max(0.0, y))))

    def key(self, key):
        """@return "next" or "stop" when this picture is finished"""
        if key.isdigit() and 1 <= int(key) <= len(KINDS):
            self.kind = KINDS[int(key) - 1]
        elif key == "u":
            if self.points:
                self.points.pop()
            elif self.lines:
                self.lines.pop()
        elif key in (" ", "n", "q"):
            if len(self.points) > 1:
                # From near to far: the lower end comes first.
                points = self.points if self.points[0][1] >= self.points[-1][1] else self.points[::-1]
                self.lines.append((self.kind, points))
            self.points = []
            return {"n": "next", "q": "stop"}.get(key)
        return None


def draw(data):
    """A plain window of OpenCV. Never tried by hand yet."""
    import cv2
    folder, count = data / "lanes", 0
    crops = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl")
    todo = [k for k, c in crops.items() if c["view"] in VIEWS and c["cut"][0] == "strip" and not (folder / f"{k}.txt").exists()]
    title = "click along a line; space: line done, 1 dashed 2 solid 3 double 4 edge, u: undo, n: next picture, q: stop"
    try:
        cv2.namedWindow(title)
    except cv2.error:
        raise Problem("This OpenCV has no windows. Remove opencv-python-headless and install opencv-python.") from None
    for key in todo:
        picture, pen, done = cv2.imread(str(data / "crops" / f"{key}.jpg")), Pen(), None
        height, width = picture.shape[:2]
        cv2.setMouseCallback(title, lambda event, x, y, *_: event == cv2.EVENT_LBUTTONDOWN and pen.click(x / width, y / height))
        while done is None:
            shown = picture.copy()
            for _, points in [*pen.lines, (pen.kind, pen.points)]:
                spots = [(int(x * width), int(y * height)) for x, y in points]
                for a in spots:
                    cv2.circle(shown, a, 3, (0, 255, 255), -1)
                for a, b in zip(spots, spots[1:]):
                    cv2.line(shown, a, b, (0, 255, 255), 2)
            cv2.putText(shown, pen.kind, (8, 24), cv2.FONT_HERSHEY_SIMPLEX, 0.7, (0, 255, 255), 2)
            cv2.imshow(title, shown)
            pressed = cv2.waitKey(50) & 0xFF
            if cv2.getWindowProperty(title, cv2.WND_PROP_VISIBLE) < 1:
                return {"drawn": count, "left": len(todo) - count}
            done = pen.key(chr(pressed)) if pressed != 0xFF else None
        if done == "stop" and not pen.lines:
            break  # This picture was not finished, so it comes again.
        write_text(folder / f"{key}.txt", text_of(pen.lines))
        count += 1
        if done == "stop":
            break
    cv2.destroyAllWindows()
    return {"drawn": count, "left": len(todo) - count}


def check(data):
    """@return how many pictures have lines, by kind"""
    crops = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl")
    kinds, files = {}, sorted((data / "lanes").glob("*.txt"))
    for f in files:
        if f.stem not in crops:
            raise Problem(f"lanes/{f.name} belongs to no picture")
        for kind, _ in parse(read_text(f, 1 << 16), f.name):
            kinds[kind] = kinds.get(kind, 0) + 1
    return {"pictures": len(files), "lines": kinds}


def run(data, only_check):
    if only_check:
        return check(data)
    try:
        import cv2  # noqa: F401
    except ImportError:
        raise Problem("opencv-python is not installed: pip install -r requirements.txt") from None
    return draw(data)
