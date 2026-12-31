# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Fills the model card. Every gap must be filled, and nothing private may be in it."""
import re

from .classes import plain
from .common import Problem, read_json, read_text

# To be written by the owner in card.json; there is no default, because nobody else knows it.
FACTS = ("version", "date", "start_weights", "training_data", "consent", "settings", "limits", "licence")
PRIVATE = re.compile(r"[\w.+-]+@[\w-]+\.\w|[A-Za-z]:[\\/](?!/)|/home/|/Users/|\\Users\\")


def fill(template, report, facts_path, mark, form):
    facts = read_json(facts_path)
    if not isinstance(facts, dict) or set(facts) != set(FACTS):
        raise Problem(f"{facts_path} must have exactly these entries: {', '.join(FACTS)}")
    for key, value in facts.items():
        if not isinstance(value, str) or not value.strip() or "TODO" in value:
            raise Problem(f"{facts_path}: {key} is not filled in")
    values = {**facts, "classes": ", ".join(f"{c} (as {plain(c)})" if c in form["plain_instead"] else c for c in form["classes"]),
              "size": "x".join(map(str, form["size"])), "model_sha256": mark,
              "results": report["text"].strip()}
    text = read_text(template)
    names = set(re.findall(r"\{\{(\w+)\}\}", text))
    if names != set(values):
        raise Problem(f"The template and the program do not fit: {sorted(names ^ set(values))}")
    out = re.sub(r"\{\{(\w+)\}\}", lambda m: values[m[1]], text)
    found = PRIVATE.search(out)
    if found:
        raise Problem(f"The model card is public, but contains an address or a local path near {found[0]!r}")
    return out
