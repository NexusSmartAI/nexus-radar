import struct
import zipfile
from unittest import mock

from radar_train import importer
from radar_train.common import read_lines

from .helper import FolderTest, export_entries, jpeg, lines, listed, make_zip, shot

NAME = "nexus-trial-20260101-1200.zip"


class ImportTest(FolderTest):
    def load(self, entries, name=NAME, **more):
        return importer.run(self.data, [make_zip(self.dir / name, entries)], "car1", **more)

    def refuses(self, words, entries):
        self.stops(words, self.load, entries)
        left = [p for p in self.data.rglob("*") if p.is_file()]
        self.assertEqual([], left)
        self.assertEqual({NAME}, {p.name for p in self.dir.iterdir() if p.is_file()})

    def pictures(self):
        return {p["id"]: p for p in read_lines(self.data / "raw" / "pictures.jsonl")}

    def test_facts_tags_and_app_in_front(self):
        names = [shot(3, 1, 5000), shot(3, 2, 20000, band=1, light="n", tagged=1), shot(3, 3, 21000, tagged=1),
                 shot(3, 4, 30000, band=9, light="u", grid="c")]
        tags = [{"t": 1, "up": 11000, "session": "s0003", "where": "back", "what": None, "complete": False,
                 "light": "dusk", "rain": False},
                {"t": 1, "up": 12000, "session": "s0003", "where": "back", "what": "person", "complete": True,
                 "light": "dusk", "rain": True},
                {"t": 1, "up": 20500, "session": "s0003", "where": "back", "what": "bicycle", "complete": True,
                 "light": "dusk", "rain": False}]
        timeline = [{"t": 1, "up": 100, "session": "s0003", "event": "in_front", "what": "home"},
                    {"t": 1, "up": 9000, "session": "s0003", "event": "camera_in_use", "camera": "0"},
                    {"t": 1, "up": 19000, "session": "s0003", "event": "in_front", "what": "camera"}]
        done = self.load(export_entries(names, tags, timeline))
        self.assertEqual((4, 4, 1, 1), (done["pictures"], done["new"], done["sessions"], done["files_not_needed"]))
        # The third one was taken half a second after a tap.
        self.assertEqual(1, done["unclear_tags"])
        p = self.pictures()
        first, second = p["car1-s0003-000001"], p["car1-s0003-000002"]
        self.assertEqual(("home", "day", "0-5", [320, 200]),
                         (first["front"], first["light"], first["speed_band"], first["size"]))
        self.assertNotIn("tag", first)
        self.assertEqual(("camera", "dusk", "5-15"), (second["front"], second["light"], second["speed_band"]))
        self.assertEqual({"where": "back", "what": "person", "rain": True}, second["tag"])
        self.assertNotIn("tag", p["car1-s0003-000003"])
        self.assertEqual("unknown", p["car1-s0003-000004"]["speed_band"])

    def test_again_adds_only_new_ones_and_notices_another_trial(self):
        names = [shot(1, 1, 1000), shot(1, 2, 2000)]
        self.load(export_entries(names[:1]))
        self.assertEqual(1, self.load(export_entries(names))["new"])
        other = [(n, v if not n.endswith(".jpg") else jpeg(seed=99)) for n, v in export_entries(names)]
        self.stops("another trial", self.load, other)
        self.assertEqual(2, len(self.pictures()))

    def test_unsafe_names(self):
        for bad in ("../x.jpg", "pictures/../../x.jpg", "/x.jpg", "C:/x.jpg", "C:x.jpg", "pictures\\x.jpg",
                    "a//b", "pictures/", "./tags.jsonl"):
            info = zipfile.ZipInfo("x")
            info.filename = bad
            with self.subTest(bad):
                self.refuses("unsafe name", export_entries([shot(1, 1, 1)]) + [(info, b"x")])

    def test_nul_byte_in_a_name(self):
        path = make_zip(self.dir / NAME, export_entries([shot(1, 1, 1)]) + [("tagsXjsonl.exe", b"x")])
        path.write_bytes(path.read_bytes().replace(b"tagsXjsonl", b"tags\0jsonl"))
        self.stops("unsafe name", importer.run, self.data, [path], "car1")

    def test_links_doubles_and_unknown_pictures(self):
        link = zipfile.ZipInfo("tags2")
        link.external_attr = 0o120777 << 16
        self.refuses("not a plain file", [(link, b"/etc/passwd")])
        self.refuses("name twice", [("a.txt", b"1"), ("A.TXT", b"2")])
        self.refuses("unknown picture name", [("pictures/s0001/new-format.jpg", b"1")])
        # Digits of other scripts are digits for Python, but not for the recorder.
        self.refuses("unknown picture name", [(shot(1, 1, 1).replace("s0001", "s\u0661"), b"1")])

    def test_encrypted(self):
        path = make_zip(self.dir / NAME, [("a.txt", b"1")])
        data = bytearray(path.read_bytes())
        data[data.find(b"PK\x01\x02") + 8] |= 1
        path.write_bytes(data)
        self.stops("encrypted", importer.run, self.data, [path], "car1")

    def test_size_is_counted_not_believed(self):
        with mock.patch.object(importer, "MAX_TEXT", 1000):
            self.refuses("larger than", [("tags.jsonl", b" " * 1001)])
        with mock.patch.object(importer, "MAX_PICTURE", 1000):
            self.refuses("larger than", export_entries([shot(1, 1, 1)]))
        with mock.patch.object(importer, "MAX_TOTAL", 1000):
            self.refuses("never saves so much", export_entries([shot(1, 1, 1)]))
        with mock.patch.object(importer, "MAX_ENTRIES", 3):
            self.refuses("too many entries", export_entries([shot(1, 1, 1)]))

    def test_a_wrong_size_in_the_index_is_found(self):
        path = make_zip(self.dir / NAME, [("tags.jsonl", b" " * 5000)])
        data = path.read_bytes()
        path.write_bytes(data.replace(struct.pack("<L", 5000), struct.pack("<L", 10)))
        self.stops("damaged", importer.run, self.data, [path], "car1")

    def test_cut_off_or_not_a_zip(self):
        path = make_zip(self.dir / NAME, export_entries([shot(1, 1, 1)]))
        path.write_bytes(path.read_bytes()[:-30])
        self.stops("not a complete ZIP", importer.run, self.data, [path], "car1")
        path.write_bytes(b"")
        self.stops("not a complete ZIP", importer.run, self.data, [path], "car1")

    def test_index_size_and_zip64(self):
        def end(entries, size):
            return b"PK\x05\x06" + struct.pack("<HHHHLLH", 0, 0, entries, entries, size, 0, 0)
        path = self.dir / NAME
        for words, data in (("too many", end(5, 1 << 30)), ("ZIP64", end(0xFFFF, 10)),
                            ("ZIP64", b"PK\x06\x07" + b"\0" * 16 + end(5, 10))):
            path.write_bytes(data)
            self.stops(words, importer.run, self.data, [path], "car1")

    def test_damaged_picture_is_left_out_and_counted(self):
        names = [shot(1, 1, 1), shot(1, 2, 2)]
        entries = [(n, b"\xff\xd8 no picture" if n == names[0] else v) for n, v in export_entries(names)]
        done = self.load(entries)
        self.assertEqual((1, 1, 0), (done["pictures"], done["damaged"], done["listed_but_missing"]))

    def test_list_and_names_must_agree(self):
        name = shot(1, 1, 1)
        wrong = {**listed(name), "light": "night"}
        self.refuses("do not say the same", [("pictures.jsonl", lines([wrong])), (name, jpeg())])
        self.refuses("not in pictures.jsonl", [("pictures.jsonl", ""), (name, jpeg())])
        self.refuses("'speed_band' is missing", [("pictures.jsonl", lines([{"file": name}])), (name, jpeg())])
        self.refuses("not valid JSON", [("pictures.jsonl", '{"file": NaN}'), (name, jpeg())])
        self.refuses("not valid JSON", [("pictures.jsonl", "[" * 100000), (name, jpeg())])
        self.refuses("pictures.jsonl is missing", [(name, jpeg())])

        for key, value in (("t", 5), ("up", 5), ("changed_cells", 3), ("compared", "screen"), ("tagged", True)):
            with self.subTest(key):
                self.refuses("do not say the same", [("pictures.jsonl", lines([{**listed(name), key: value}])), (name, jpeg())])

    def test_first_picture_of_a_tag_counts(self):
        # The label begins 3 s after the tap, but the line is written a moment after the tap.
        tag = {"t": 1, "up": 10300, "session": "s0001", "where": "left", "what": "kerb", "complete": True,
               "light": None, "rain": False}
        done = self.load(export_entries([shot(1, 1, 13010, light="u", tagged=1)], [tag]))
        self.assertEqual(0, done["unclear_tags"])
        p = self.pictures()["car1-s0001-000001"]
        self.assertEqual(("kerb", "unknown"), (p["tag"]["what"], p["light"]))

    def test_marked_view(self):
        def begin(session, up, area, event="session_start", **more):
            return {"t": 1, "up": up, "session": session, "event": event, "usage_access": True, "view_area": area, **more}

        def front(session, up, what):
            return {"t": 1, "up": up, "session": session, "event": "in_front", "what": what}
        timeline = [
            begin("s0001", 100, None), front("s0001", 110, "home"),
            {"t": 1, "up": 5000, "event": "view_area", "area": "320,200,10,20,110,120"},
            front("s0001", 8000, "camera"),
            # The player slept: a new session of the same recorder, which does not repeat the app in front.
            begin("s0002", 20000, "320,200,10,20,110,120"),
            front("s0002", 21000, "home"),
            {"t": 1, "up": 30000, "session": "s0002", "event": "recorder_stop", "why": "stopped"},
            # Marked while nothing records: it belongs to no session.
            {"t": 1, "up": 31000, "event": "view_area", "area": "320,200,0,0,50,50"},
            begin("s0002", 40000, "640,400,0,0,50,50", "session_continued", usage_access=False)]
        names = [shot(1, 1, 2000, grid="c"), shot(1, 2, 6000), shot(1, 3, 9000, grid="c"), shot(2, 1, 20500, grid="c"),
                 shot(2, 2, 22000), shot(2, 3, 35000), shot(2, 4, 41000, grid="c")]
        done = self.load(export_entries(names, (), timeline))
        area = [10, 20, 110, 120]
        self.assertEqual({"320x200: [10, 20, 110, 120]": 2}, done["marked_views"])
        self.assertEqual([("home", None), ("home", area), ("camera", None), ("camera", None), ("home", area),
                          ("unknown", None), ("unknown", None)],
                         [(p["front"], p.get("view_area")) for p in self.pictures().values()])

    def test_marked_view_of_another_form(self):
        for bad in ("1,2,3", "320,200,50,0,50,10", "320,200,0,0,400,10", 5):
            with self.subTest(bad):
                self.refuses("unknown form of the marked view", export_entries([shot(1, 1, 9)], (), [
                    {"up": 1, "session": "s0001", "event": "session_start", "view_area": bad}]))

    def test_unknown_tag(self):
        tag = {"up": 1, "session": "s0001", "where": "front", "what": "spaceship", "complete": True}
        self.refuses("unknown tag", export_entries([shot(1, 1, 1)], [tag]))

    def test_parts(self):
        def part(n, of):
            return self.dir / f"nexus-trial-20260101-1200-part{n}of{of}.zip"
        a, b = shot(1, 1, 1), shot(1, 2, 2)
        one = make_zip(part(1, 2), [("pictures.jsonl", lines([listed(a), listed(b)])), (a, jpeg())])
        two = make_zip(part(2, 2), [(b, jpeg(seed=1))])
        self.stops("Parts are missing: [2]", importer.run, self.data, [one], "car1")
        self.assertEqual(1, importer.run(self.data, [one], "car1", True)["listed_but_missing"])
        self.assertEqual(2, importer.run(self.data, [two, one], "car1")["pictures"])
        other = make_zip(self.dir / "nexus-trial-20260102-1200-part2of2.zip", [(b, jpeg())])
        self.stops("several exports", importer.run, self.data, [one, other], "car1")
        report = make_zip(self.dir / "nexus-trial-20260101-1200-report.zip", [("report.json", "{}")])
        self.stops("no pictures", importer.run, self.data, [report], "car1")

    def test_trial_name(self):
        for bad in ("", "../x", "Car", "con", "a" * 21):
            with self.subTest(bad):
                self.stops("name", importer.run, self.data, [], bad)
