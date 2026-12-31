# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Shared helpers: errors with a clear text, limited reading, whole-file writing, folders."""
import hashlib
import io
import json
import os
import re
import time
import warnings
from pathlib import Path

from PIL import Image

REPO = Path(__file__).resolve().parents[2]
TRAINING = REPO / "training"
MAX_PICTURE_BYTES = 16 << 20
MAX_PIXELS = 4096 * 4096
ID = re.compile(r"[a-z0-9][a-z0-9-]{0,79}")
# Names that Windows gives to devices, with or without an ending.
DEVICES = re.compile(r"(con|prn|aux|nul|com\d|lpt\d)")


class Problem(Exception):
    """Something the user can understand and repair. Shown without a stack trace."""


def data_dir(path):
    """The working folder. Private pictures must not get into a folder that git would publish."""
    p = Path(path).resolve()
    allowed = TRAINING / "data"
    if p.is_relative_to(REPO) and not p.is_relative_to(allowed):
        raise Problem(f"The working folder is inside the repository. Use {allowed} or a folder outside.")
    return p


def name_ok(name):
    return bool(ID.fullmatch(name)) and not DEVICES.fullmatch(name)


def need_name(name):
    if not isinstance(name, str) or not name_ok(name):
        raise Problem(f"Not a usable name: {str(name)[:80]!r}. Use small letters, digits and '-'.")
    return name


def _no_constant(text):
    raise ValueError(f"{text} is not a number")


def parse_json(text, where):
    try:
        return json.loads(text, parse_constant=_no_constant)
    except (ValueError, RecursionError) as e:
        raise Problem(f"{where} is not valid JSON: {str(e)[:120]}") from None


def read_bytes(path, limit):
    path = Path(path)
    try:
        with open(path, "rb") as f:
            data = f.read(limit + 1)
    except OSError as e:
        raise Problem(f"Cannot read {path}: {e.strerror}") from None
    if len(data) > limit:
        raise Problem(f"{path} is larger than {limit} bytes")
    return data


def read_text(path, limit=64 << 20):
    try:
        return read_bytes(path, limit).decode("utf-8-sig")
    except UnicodeDecodeError:
        raise Problem(f"{path} is not UTF-8 text") from None


def read_json(path):
    return parse_json(read_text(path), str(path))


def parse_lines(text, where):
    """JSON lines, each one an object."""
    out = []
    for n, line in enumerate(text.split("\n"), 1):
        if not line.strip():
            continue
        value = parse_json(line, f"{where}, line {n},")
        if not isinstance(value, dict):
            raise Problem(f"{where}, line {n}: expected an object")
        out.append(value)
    return out


def read_lines(path):
    return parse_lines(read_text(path), str(path))


def write_bytes(path, data):
    """Writes beside the target first, so that an interruption never leaves half a file."""
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".tmp")
    tmp.write_bytes(data)
    for wait in (0.1, 0.5, 2, 5, None):
        try:
            return os.replace(tmp, path)
        except PermissionError:  # Windows, while another program reads the old file, such as a virus scanner.
            if wait is None:
                raise
            time.sleep(wait)


def write_text(path, text):
    write_bytes(path, text.encode("utf-8"))


def write_json(path, value):
    write_text(path, json.dumps(value, indent=1, ensure_ascii=False, allow_nan=False) + "\n")


def write_lines(path, items):
    write_text(path, "".join(json.dumps(i, ensure_ascii=False, allow_nan=False) + "\n" for i in items))


def sha256(path):
    h = hashlib.sha256()
    try:
        with open(path, "rb") as f:
            while chunk := f.read(1 << 20):
                h.update(chunk)
    except OSError as e:
        raise Problem(f"Cannot read {path}: {e.strerror}") from None
    return h.hexdigest()


def open_picture(data, where, formats=("JPEG",)):
    """Decodes a picture completely, as RGB without any extra data. Raises Problem when it is damaged or too big."""
    if len(data) > MAX_PICTURE_BYTES:
        raise Problem(f"{where}: the picture file is too large")
    try:
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", Image.DecompressionBombWarning)  # the limit below is stricter
            with Image.open(io.BytesIO(data), formats=formats) as image:
                if image.width * image.height > MAX_PIXELS:
                    raise Problem(f"{where}: {image.width}x{image.height} is too large")
                return Image.frombytes("RGB", image.size, image.convert("RGB").tobytes())
    except Problem:
        raise
    except Exception as e:  # Pillow raises many kinds for damaged files
        raise Problem(f"{where}: damaged picture ({type(e).__name__})") from None


def load_picture(path):
    return open_picture(read_bytes(path, MAX_PICTURE_BYTES), str(path))


def save_picture(image, path):
    out = io.BytesIO()
    image.save(out, "JPEG", quality=95, subsampling=0)
    write_bytes(path, out.getvalue())


def full_speed():
    """
    Windows 11 slows programs without a window down to save energy: a step of the training took 1.5 seconds and not 0.2.
    This asks for the normal speed, for this process only. Elsewhere it does nothing.
    """
    if os.name != "nt":
        return False
    import ctypes
    from ctypes import wintypes

    class Throttling(ctypes.Structure):
        _fields_ = [("version", wintypes.ULONG), ("control", wintypes.ULONG), ("state", wintypes.ULONG)]
    kernel = ctypes.WinDLL("kernel32")
    kernel.GetCurrentProcess.restype = wintypes.HANDLE
    kernel.SetProcessInformation.argtypes = [wintypes.HANDLE, ctypes.c_int, ctypes.c_void_p, wintypes.DWORD]
    # 4: ProcessPowerThrottling. 1 + 4: execution speed and timer resolution. State 0: do not throttle.
    value = Throttling(1, 1 + 4, 0)
    return bool(kernel.SetProcessInformation(kernel.GetCurrentProcess(), 4, ctypes.byref(value), ctypes.sizeof(value)))


def by_id(items, where):
    out = {}
    for item in items:
        key = need_name(item.get("id"))
        if key in out:
            raise Problem(f"{where}: {key} is there twice")
        out[key] = item
    return out
