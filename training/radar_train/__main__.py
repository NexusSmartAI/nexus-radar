"""python -m radar_train STEP. The guide is training/README.md."""
import argparse
import json
import sys
from pathlib import Path

from . import crop, detect, export, importer, labels, prepare, privacy, report, split, train, weights
from .common import REPO, TRAINING, Problem, data_dir


def parser():
    p = argparse.ArgumentParser(prog="radar_train", description="From the trial recorder to the model in the app")
    p.add_argument("--data", default=str(TRAINING / "data"), help="working folder with private pictures")
    p.add_argument("--runs", default=str(TRAINING / "runs"), help="folder for training runs and reports")
    s = p.add_subparsers(dest="step", required=True)
    c = s.add_parser("import", help="read ZIP files of the trial recorder")
    c.add_argument("zips", nargs="+")
    c.add_argument("--trial", required=True, help="short name of this trial, for example car1")
    c.add_argument("--incomplete", action="store_true", help="go on although parts are missing")
    c = s.add_parser("crop", help="cut the camera views out of the screen pictures")
    c.add_argument("--views", type=Path, required=True, help="views.json, see views.example.json")
    c.add_argument("--drop-labels", action="store_true", help="put labels aside whose view is now cut in another way")
    c = s.add_parser("prelabel", help="let a published model suggest boxes")
    c.add_argument("--weights", type=Path, required=True)
    c.add_argument("--model", default="yolox-x", help="YOLOX name of these weights")
    s.add_parser("start-labels", help="copy suggestions to the label folder, for correction")
    s.add_parser("check-labels", help="check the label files")
    s.add_parser("blur", help="blur faces and number plates")
    s.add_parser("split", help="share out the sessions to training, validation and test")
    c = s.add_parser("prepare", help="write the data set for YOLOX")
    c.add_argument("--only", nargs="+", default=["front", "rear", "left", "right", "top"], help="views to use")
    c = s.add_parser("start-weights", help="adapt published 80-class weights to our classes")
    c.add_argument("--weights", type=Path, required=True)
    c = s.add_parser("train", help="start YOLOX")
    c.add_argument("--weights", type=Path)
    c.add_argument("--scratch", action="store_true", help="without published weights")
    c.add_argument("--batch", type=int, default=16)
    c.add_argument("--resume", action="store_true")
    c.add_argument("--no-fp16", action="store_true")
    c.add_argument("--dry", action="store_true", help="only show the command")
    c = s.add_parser("to-ncnn", help="export the trained model and compare it")
    c.add_argument("--weights", type=Path, required=True)
    c.add_argument("--pnnx", type=Path, required=True, help="the pnnx program")
    for name, text in (("predict", "run the exported model on the test pictures"),
                       ("package", "put the tested model into models/")):
        c = s.add_parser(name, help=text)
        c.add_argument("--param", type=Path, required=True)
        c.add_argument("--bin", type=Path, required=True)
    c.add_argument("--facts", type=Path, required=True, help="card.json, see card.example.json")
    c = s.add_parser("report", help="misses for each class, view, light and speed")
    c.add_argument("--min-score", type=float, default=report.SCORE)
    s.add_parser("checksums", help="check the files in models/")
    return p


def do(a):
    data, runs = data_dir(a.data), Path(a.runs).resolve()
    if runs.is_relative_to(REPO) and not runs.is_relative_to(TRAINING / "runs"):
        raise Problem(f"The folder for runs is inside the repository. Use {TRAINING / 'runs'} or a folder outside.")
    if a.step == "import":
        return importer.run(data, a.zips, a.trial, a.incomplete)
    if a.step == "crop":
        return crop.run(data, a.views, a.drop_labels)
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
        return prepare.run(data, a.only)
    if a.step == "start-weights":
        return weights.run(a.weights, runs / "start.pth")
    if a.step == "train":
        return train.run(data, runs, a.weights, a.scratch, a.batch, a.resume, not a.no_fp16, a.dry)
    if a.step == "to-ncnn":
        files = export.to_ncnn(a.weights, a.pnnx.resolve(), runs / "ncnn")
        return {**files, **export.compare(data, a.weights, files["param"], files["weights"])}
    if a.step == "predict":
        mark = export.model_mark(a.param, a.bin)
        return detect.predict(data, detect.NcnnModel(a.param, a.bin, prepare.SIZE), mark)
    if a.step == "report":
        return report.run(data, runs, a.min_score)
    if a.step == "package":
        return export.package(a.param, a.bin, runs / "report.json", a.facts)
    return export.check_sums(REPO / "models")


def main(argv=None):
    a = parser().parse_args(argv)
    try:
        print(json.dumps(do(a), indent=1))
        return 0
    except Problem as e:
        print(f"Stopped: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
