# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Takes the fixed picture size out of a YOLOX file: python -m radar_train free-shape --model a.onnx --out b.onnx

The network itself works for each size that is a multiple of 32. Only the notes about the shapes in the file name one
size. This removes the notes for the values inside and gives height, width and lines a name instead of a number. No
weight and no step of the network is changed. It reads the file format of ONNX (protobuf) itself and needs no library.
"""
import struct

from .common import Problem, read_bytes, sha256, write_bytes

MAX_FILE = 64 * 1024 * 1024  # As in ModelFile.java.
HEIGHT, WIDTH, LINES = "height", "width", "lines"
# Field numbers of onnx.proto.
MODEL_GRAPH = 7
GRAPH_NODE, GRAPH_INITIALIZER, GRAPH_INPUT, GRAPH_OUTPUT, GRAPH_VALUE_INFO = 1, 5, 11, 12, 13
VALUE_NAME, VALUE_TYPE = 1, 2
TYPE_TENSOR = 1
TENSOR_TYPE_SHAPE = 2
SHAPE_DIM = 1
DIM_VALUE, DIM_PARAM = 1, 2


def _number(data, at):
    value = shift = 0
    while True:
        if at >= len(data) or shift > 63:
            raise Problem("This is not an ONNX file")
        byte = data[at]
        at += 1
        value |= (byte & 127) << shift
        shift += 7
        if byte < 128:
            return value, at


def _varint(value):
    out = bytearray()
    while value > 127:
        out.append(value & 127 | 128)
        value >>= 7
    out.append(value)
    return bytes(out)


def fields(data):
    """@return (field number, value, all bytes of this field); a value is a number, or bytes"""
    out, at = [], 0
    while at < len(data):
        start = at
        key, at = _number(data, at)
        kind = key & 7
        if kind == 0:
            value, at = _number(data, at)
        else:
            if kind == 2:
                size, at = _number(data, at)
            elif kind in (1, 5):
                size = 8 if kind == 1 else 4
            else:
                raise Problem("This is not an ONNX file")
            if at + size > len(data):
                raise Problem("The ONNX file is cut off")
            value, at = data[at:at + size], at + size
        out.append((key >> 3, value, data[start:at]))
    return out


def block(number, data):
    return _varint(number << 3 | 2) + _varint(len(data)) + data


def _change(data, number, change):
    """The same message, with each field of this number changed."""
    return b"".join(block(f, change(v)) if f == number else whole for f, v, whole in fields(data))


def _dims(info):
    """The sizes of an input or output; a name when it is free."""
    for number in (VALUE_TYPE, TYPE_TENSOR, TENSOR_TYPE_SHAPE):
        info = next((v for f, v, _ in fields(info) if f == number), b"")
    return [next((v if f == DIM_VALUE else v.decode() for f, v, _ in fields(d) if f in (DIM_VALUE, DIM_PARAM)), None)
            for f, d, _ in fields(info) if f == SHAPE_DIM]


def _named(info, names):
    """@param names for each size its new name, or None to leave it"""
    left = list(names)

    def dim(old):
        name = left.pop(0)
        return old if name is None else block(DIM_PARAM, name.encode())

    return _change(info, VALUE_TYPE, lambda t: _change(t, TYPE_TENSOR, lambda s: _change(
        s, TENSOR_TYPE_SHAPE, lambda d: _change(d, SHAPE_DIM, dim))))


def _reshapes_are_free(graph):
    """Each Reshape must leave the number of lines open (-1); a fixed number would belong to one size."""
    targets, values = [], {}
    for f, v, _ in fields(graph):
        if f == GRAPH_NODE:
            node = fields(v)
            if any(n == 4 and op == b"Reshape" for n, op, _ in node):
                targets.append([name for n, name, _ in node if n == 1][1])
        elif f == GRAPH_INITIALIZER:
            tensor = fields(v)
            name = next((x for n, x, _ in tensor if n == 8), b"")
            values[name] = next((x for n, x, _ in tensor if n == 9), b"")
    for t in targets:
        raw = values.get(t, b"")
        numbers = struct.unpack(f"<{len(raw) // 8}q", raw[:len(raw) // 8 * 8])
        if len(numbers) != 3 or numbers[2] != -1:
            return False
    return bool(targets)


def free(data):
    """@param data the bytes of a YOLOX file with one input and one output @return the bytes of the changed file"""
    graph = [v for f, v, _ in fields(data) if f == MODEL_GRAPH]
    if len(graph) != 1:
        raise Problem("This is not an ONNX file")
    parts = fields(graph[0])
    inputs = [v for f, v, _ in parts if f == GRAPH_INPUT]
    outputs = [v for f, v, _ in parts if f == GRAPH_OUTPUT]
    if len(inputs) != 1 or len(outputs) != 1 or len(_dims(inputs[0])) != 4 or len(_dims(outputs[0])) != 3:
        raise Problem("One input with four sizes and one output with three were expected")
    if not _reshapes_are_free(graph[0]):
        raise Problem("A Reshape inside has a fixed size")
    out = []
    for f, v, whole in parts:
        if f == GRAPH_VALUE_INFO:
            continue
        if f == GRAPH_INPUT:
            whole = block(f, _named(v, (None, None, HEIGHT, WIDTH)))
        elif f == GRAPH_OUTPUT:
            whole = block(f, _named(v, (None, LINES, None)))
        out.append(whole)
    return _change(data, MODEL_GRAPH, lambda _: b"".join(out))


def shapes(data):
    """Sizes of the input and of the output, for a check."""
    graph = next(v for f, v, _ in fields(data) if f == MODEL_GRAPH)
    return [_dims(v) for f, v, _ in fields(graph) if f in (GRAPH_INPUT, GRAPH_OUTPUT)]


def run(source, target):
    data = free(read_bytes(source, MAX_FILE))
    write_bytes(target, data)
    return {"source_sha256": sha256(source), "written": str(target), "sha256": sha256(target), "shapes": shapes(data)}
