# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""python -m radar_train STEP. The guide is training/README.md."""
import argparse
import json
import sys
from pathlib import Path

from . import (apply, crop, detect, export, free_shape, importer, join, labels, lanes, moments, measure, prepare, privacy, progress, report,
               sheets, split, suggest, teacher, train, weights)
from .common import REPO, TRAINING, Problem, data_dir, full_speed, need_name


def parser():
    p = argparse.ArgumentParser(prog="radar_train", description="From recorded pictures to the model in the app")
    p.add_argument("--data", default=str(TRAINING / "data"), help="working folder with private pictures")
    p.add_argument("--runs", default=str(TRAINING / "runs"), help="folder for training runs and reports")
    s = p.add_subparsers(dest="step", required=True)
    c = s.add_parser("import", help="read ZIP files of the recorder")
    c.add_argument("zips", nargs="+")
    c.add_argument("--trial", required=True, help="short name of this trial, for example car1")
    c.add_argument("--incomplete", action="store_true", help="go on although parts are missing")
    c = s.add_parser("crop", help="cut the camera views out of the screen pictures")
    c.add_argument("--views", type=Path, required=True, help="views.json, see views.example.json")
    c.add_argument("--drop-labels", action="store_true", help="put labels aside whose view is now cut in another way")
    c = s.add_parser("moments", help="cut the most useful pictures out of the videos of the player's recorder")
    c.add_argument("--videos", nargs="+", required=True, help="folders or files; all videos of a drive together")
    c.add_argument("--log", nargs="*", default=[], help="unsure.jsonl of Radar, or the ZIP files of the recorder with it")
    c.add_argument("--trial", required=True, help="short name of this trial, for example car1")
    c.add_argument("--each", type=float, default=0, help="also one picture of all views each so many seconds")
    c.add_argument("--most", type=int, default=500, help="so many notes of Radar at most")
    c.add_argument("--keep-still", action="store_true", help="also regular pictures in which nothing has moved")
    c = s.add_parser("suggest", help="let the model of the app look carefully and suggest boxes")
    c.add_argument("--model", type=Path, default=suggest.MODEL)
    c.add_argument("--jobs", type=int, help="programs side by side")
    c = s.add_parser("look", help="let a large model, D-FINE-X, look at the strips")
    c.add_argument("--source", type=Path, required=True, help="folder with the source of D-FINE")
    c.add_argument("--weights", type=Path, required=True, help="dfine_x_coco.pth")
    s.add_parser("names", help="learn three-wheeler and van from data/named.jsonl, for the suggestions")
    s.add_parser("join", help="join the large model with suggest, for the sheets")
    s.add_parser("sheets", help="draw six strips on each sheet, for checking by eye")
    c = s.add_parser("apply", help="check the corrections of the sheets and write the labels")
    c.add_argument("--only", nargs="+", type=int, help="numbers of sheets")
    c.add_argument("--show", action="store_true", help="also draw these sheets as they are now, into data/corrected")
    c.add_argument("--check", action="store_true", help="write no labels")
    s.add_parser("count", help="how many of each class are there, and what is too rare")
    c = s.add_parser("next", help="put the pictures to draw next into data/next")
    c.add_argument("--count", type=int, default=100)
    c = s.add_parser("lanes", help="draw the lines of lanes")
    c.add_argument("--check", action="store_true", help="only check what is drawn")
    c = s.add_parser("prelabel", help="let a published model suggest boxes")
    c.add_argument("--weights", type=Path, required=True)
    c.add_argument("--model", default="yolox-x", help="YOLOX name of these weights")
    s.add_parser("start-labels", help="copy suggestions to the label folder, for correction")
    s.add_parser("check-labels", help="check the label files")
    s.add_parser("blur", help="blur faces and number plates")
    s.add_parser("split", help="share out the sessions to training, validation and test")
    c = s.add_parser("prepare", help="write the data set for YOLOX")
    c.add_argument("--only", nargs="+", default=["front", "rear", "left", "right", "top"], help="views to use")
    c.add_argument("--form", choices=prepare.FORMS, default="strip", help="strip: videos of the recorder; stretch: all others")
    c.add_argument("--fewest", type=int, default=prepare.FEWEST, help="a class with fewer boxes learns the plain word")
    c.add_argument("--fewest-drives", type=int, default=prepare.FEWEST_SESSIONS, help="the same for a class from fewer drives")
    c.add_argument("--classes", choices=prepare.SETS, default="all", help="round: only what is labelled on the sheets")
    c.add_argument("--heads", choices=prepare.HEADS, default="all",
                   help="which heads are blurred for the training. large: only those that could be recognised in the small picture; none: for "
                        "pictures that never leave the PC")
    c.add_argument("--parts", nargs="+", choices=(*split.PARTS, split.LATE), help="write only these")
    c = s.add_parser("start-weights", help="adapt published 80-class weights to our classes")
    c.add_argument("--weights", type=Path, required=True)
    c = s.add_parser("train", help="train")
    c.add_argument("--name", default="radar", help="the results go to runs/NAME")
    c.add_argument("--weights", type=Path)
    c.add_argument("--scratch", action="store_true", help="without published weights")
    c.add_argument("--freeze", choices=train.FREEZE, default="first", help="whether the part that sees shapes stands still")
    c.add_argument("--epochs", type=int, default=40)
    c.add_argument("--minutes", type=float, default=0, help="at most so long; the learning rate falls in time for it")
    c.add_argument("--batch", type=int, default=16)
    c.add_argument("--rate", type=float, default=0.01, help="learning rate for 64 pictures at once")
    c.add_argument("--mosaics", type=float, default=0, help="share of the batches that are mosaics, 0 to 1")
    c.add_argument("--seed", type=int, default=1)
    c = s.add_parser("blend", help="weights between the start and the trained ones")
    c.add_argument("--start", type=Path, required=True)
    c.add_argument("--weights", type=Path, required=True)
    c.add_argument("--share", type=float, required=True, help="of the trained ones, 0 to 1")
    c.add_argument("--out", type=Path, required=True)
    c = s.add_parser("to-onnx", help="export the trained model and compare it")
    c.add_argument("--weights", type=Path, required=True)
    c.add_argument("--name", default="", help="the file goes to runs/onnx/NAME")
    for name, text in (("predict", "run the exported model on the test pictures"),
                       ("package", "put the tested model into models/")):
        c = s.add_parser(name, help=text)
        c.add_argument("--model", type=Path, required=True, help="the file radar.onnx")
    c.add_argument("--facts", type=Path, required=True, help="card.json, see card.example.json")
    c = s.add_parser("measure", help="compare models by what the app itself would show")
    c.add_argument("--radar", type=Path, default=REPO, help="folder of nexus-radar whose Java classes are asked")
    c.add_argument("--models", type=Path, nargs="+", required=True,
                   help="*.onnx, each in a folder of its own with its labels.txt; first the present one")
    c.add_argument("--parts", nargs="+", choices=("val", "train", "test", split.LATE), default=["val"])
    c.add_argument("--final", action="store_true", help="the test parts, once, when everything is decided")
    c = s.add_parser("calibrate", help="make a model as sure as the present one: no more wrong boxes with the limits of the app")
    c.add_argument("--radar", type=Path, default=REPO, help="folder of nexus-radar whose Java classes are asked")
    c.add_argument("--models", type=Path, nargs=2, required=True, help="the present file and the exported new one")
    c.add_argument("--weights", type=Path, required=True, help="the weights that the new file was made of")
    c.add_argument("--out", type=Path, required=True, help="gets the changed weights; export them again")
    c = s.add_parser("report", help="misses for each class, view, light and speed")
    c.add_argument("--min-score", type=float, default=report.SCORE)
    c = s.add_parser("free-shape", help="let a YOLOX file take pictures of each size, a multiple of 32")
    c.add_argument("--model", type=Path, required=True)
    c.add_argument("--out", type=Path, required=True)
    s.add_parser("checksums", help="check the files in models/")
    return p


def do(a):
    data, runs = data_dir(a.data), Path(a.runs).resolve()
    if runs.is_relative_to(REPO) and not runs.is_relative_to(TRAINING / "runs"):
        raise Problem(f"The folder for runs is inside the repository. Use {TRAINING / 'runs'} or a folder outside.")
    if getattr(a, "name", ""):
        need_name(a.name)
    if a.step == "import":
        return importer.run(data, a.zips, a.trial, a.incomplete)
    if a.step == "crop":
        return crop.run(data, a.views, a.drop_labels)
    if a.step == "moments":
        return moments.run(data, a.videos, a.log, a.trial, a.each, a.most, a.keep_still)
    if a.step == "suggest":
        return suggest.run(data, a.model, a.jobs)
    if a.step == "look":
        return teacher.run(data, a.source, a.weights)
    if a.step == "names":
        return join.learn_names(data)
    if a.step == "join":
        return join.run(data)
    if a.step == "sheets":
        return sheets.run(data)
    if a.step == "apply":
        return apply.run(data, a.only, a.show, a.check)
    if a.step == "count":
        return progress.count(data)
    if a.step == "next":
        return progress.following(data, a.count)
    if a.step == "lanes":
        return lanes.run(data, a.check)
    if a.step == "prelabel":
        return detect.prelabel(data, detect.TorchModel(a.weights, exp_name=a.model))
    if a.step == "start-labels":
        return labels.start(data)
    if a.step == "check-labels":
        crops, found, faults, notes = labels.check(data)
        for line in [f"FAULT {f}" for f in faults] + [f"LOOK  {n}" for n in notes]:
            print(line)
        if faults:
            raise Problem(f"{len(faults)} faults")
        return {"views": len(crops), "checked": len(found), "boxes": sum(map(len, found.values())), "to_look_at": len(notes)}
    if a.step == "blur":
        return privacy.run(data)
    if a.step == "split":
        return split.run(data)
    if a.step == "prepare":
        return prepare.run(data, a.only, a.form, a.fewest, a.fewest_drives, a.classes, a.heads, a.parts)
    if a.step == "start-weights":
        return weights.run(a.weights, runs / "start.pth", prepare.read_form(data)["classes"])
    if a.step == "train":
        return train.run(data, runs, a.name, a.weights, a.scratch, a.freeze, a.epochs, a.batch, a.rate, a.mosaics, a.seed, a.minutes)
    if a.step == "blend":
        return weights.run_blend(a.start, a.weights, a.share, a.out)
    if a.step == "to-onnx":
        path = export.to_onnx(a.weights, runs / "onnx" / a.name, prepare.read_form(data))
        return {"model": str(path), **export.compare(data, a.weights, path)}
    if a.step == "predict":
        form = prepare.read_form(data)
        return detect.predict(data, detect.OnnxModel(a.model, tuple(form["size"])), export.model_mark(a.model), form["classes"])
    if a.step == "calibrate":
        return measure.calibrate(data, a.radar, a.models, a.weights, a.out)
    if a.step == "measure":
        return measure.run(data, runs, a.radar, a.models, a.parts, a.final)
    if a.step == "report":
        return report.run(data, runs, a.min_score)
    if a.step == "package":
        return export.package(a.model, runs / "report.json", a.facts, prepare.read_form(data))
    if a.step == "free-shape":
        return free_shape.run(a.model, a.out)
    return export.check_sums(REPO / "models")


def main(argv=None):
    a = parser().parse_args(argv)
    full_speed()
    try:
        print(json.dumps(do(a), indent=1))
        return 0
    except Problem as e:
        print(f"Stopped: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
