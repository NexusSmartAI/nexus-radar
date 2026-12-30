# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

import struct
import unittest

from radar_train import free_shape as fs
from radar_train.common import Problem


def number(field, value):
    return fs._varint(field << 3) + fs._varint(value)


def info(name, sizes):
    dims = b"".join(fs.block(fs.SHAPE_DIM, number(fs.DIM_VALUE, s)) for s in sizes)
    tensor = number(1, 1) + fs.block(fs.TENSOR_TYPE_SHAPE, dims)
    return fs.block(fs.VALUE_NAME, name) + fs.block(fs.VALUE_TYPE, fs.block(fs.TYPE_TENSOR, tensor))


def model(reshape=(1, 85, -1)):
    """A made-up file with the parts that matter: one Reshape, its numbers, weights, input, output and a note."""
    node = fs.block(1, b"x") + fs.block(1, b"to") + fs.block(4, b"Reshape")
    to = fs.block(8, b"to") + fs.block(9, struct.pack("<3q", *reshape))
    weights = fs.block(8, b"w") + fs.block(9, bytes(range(256)) * 3)
    graph = (fs.block(fs.GRAPH_NODE, node) + fs.block(fs.GRAPH_INITIALIZER, to) + fs.block(fs.GRAPH_INITIALIZER, weights)
             + fs.block(fs.GRAPH_INPUT, info(b"images", (1, 3, 416, 416)))
             + fs.block(fs.GRAPH_OUTPUT, info(b"output", (1, 3549, 85)))
             + fs.block(fs.GRAPH_VALUE_INFO, info(b"inside", (1, 16, 208, 208))))
    return number(1, 8) + fs.block(fs.MODEL_GRAPH, graph) + fs.block(8, number(2, 11))


class FreeShape(unittest.TestCase):
    def test_only_the_notes_about_sizes_change(self):
        old, new = model(), fs.free(model())
        self.assertEqual([[1, 3, 416, 416], [1, 3549, 85]], fs.shapes(old))
        self.assertEqual([[1, 3, "height", "width"], [1, "lines", 85]], fs.shapes(new))
        parts = [[(f, whole) for f, _, whole in fs.fields(next(v for f, v, _ in fs.fields(d) if f == fs.MODEL_GRAPH))]
                 for d in (old, new)]
        kept = (fs.GRAPH_NODE, fs.GRAPH_INITIALIZER)
        self.assertEqual(*[[p for p in all_ if p[0] in kept] for all_ in parts])
        self.assertNotIn(fs.GRAPH_VALUE_INFO, [f for f, _ in parts[1]])
        self.assertEqual(fs.fields(old)[0], fs.fields(new)[0])
        self.assertEqual(fs.fields(old)[-1], fs.fields(new)[-1])
        self.assertEqual(new, fs.free(new), "a second time changes nothing")

    def test_refuses_what_it_cannot_change(self):
        with self.assertRaises(Problem):
            fs.free(model((1, 85, 2704)))
        for damaged in (b"", b"no onnx", model()[:-400]):
            with self.assertRaises(Problem):
                fs.free(damaged)


if __name__ == "__main__":
    unittest.main()
