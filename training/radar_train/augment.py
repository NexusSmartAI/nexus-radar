# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Changes the training pictures a little, each time in another way, on the graphics card and a whole batch at once.

Boxes have no left and right, so a strip may be mirrored; that vehicles keep to the left is then wrong in half of the pictures,
which does not matter for saying what a thing is. A camera in a car does not lean, so nothing is turned. All that light, dirt
and the noise of a dark picture do is made here, too. Mosaics put four strips together.
"""
import torch
import torch.nn.functional as F

FLIP = 0.5
SCALE = (0.8, 1.25)          # times as large
SHIFT = 0.06                 # of the width and the height
MOSAIC_SCALE = (0.5, 0.9)
BRIGHT, CONTRAST, COLOUR, TINT = 0.35, 0.3, 0.4, 0.08
DARK = 0.15                  # share of the pictures that become evening
NOISE, SOFT = 0.3, 0.25
KEPT = 0.3                   # less than this share of a box still visible: it is no longer learned
SMALLEST = 3                 # points


def _between(low, high, n, device):
    return low + (high - low) * torch.rand(n, device=device)


def move(pictures, boxes, zoom, right, down, flip):
    """
    @param pictures n x 3 x h x w  @param boxes list of k x 5: class, left, top, right, bottom in points
    @param zoom, right, down, flip one value for each picture; right and down in points, after the zoom around the middle
    @return the same two; what comes in from outside is black, as the corners of a strip are
    """
    n, _, h, w = pictures.shape
    side = torch.where(flip, -1.0, 1.0)
    # affine_grid asks for the way back: from a place in the new picture to the one in the old picture, from -1 to 1.
    back = torch.zeros(n, 2, 3, device=pictures.device)
    back[:, 0, 0], back[:, 1, 1] = side / zoom, 1 / zoom
    back[:, 0, 2], back[:, 1, 2] = -side * (2 * right / w) / zoom, -(2 * down / h) / zoom
    grid = F.affine_grid(back, (n, 3, h, w), align_corners=False)
    out = F.grid_sample(pictures, grid, mode="bilinear", padding_mode="zeros", align_corners=False)
    moved = []
    for i, b in enumerate(boxes):
        x = (b[:, (1, 3)] - w / 2) * zoom[i] * side[i] + w / 2 + right[i]
        y = (b[:, (2, 4)] - h / 2) * zoom[i] + h / 2 + down[i]
        whole = torch.stack([b[:, 0], x.amin(1), y.amin(1), x.amax(1), y.amax(1)], 1)
        moved.append(cut(whole, (0, 0, w, h)))
    return out, moved


def cut(boxes, area):
    """The parts of the boxes inside of an area; nearly nothing left of a box: it goes."""
    out = boxes.clone()
    out[:, (1, 3)] = out[:, (1, 3)].clamp(area[0], area[2])
    out[:, (2, 4)] = out[:, (2, 4)].clamp(area[1], area[3])
    sides, before = out[:, 3:] - out[:, 1:3], boxes[:, 3:] - boxes[:, 1:3]
    good = (sides.prod(1) >= KEPT * before.prod(1)) & (sides.amin(1) >= SMALLEST)
    return out[good]


def light(pictures, strong=True):
    """Brightness, contrast, colours, dark pictures with noise, softness. Values stay from 0 to 255."""
    n, device = len(pictures), pictures.device

    def each(low, high):
        return _between(low, high, n, device).view(n, 1, 1, 1)

    def some(share):
        return (torch.rand(n, device=device) < share).view(n, 1, 1, 1)
    out = pictures * each(1 - BRIGHT, 1 + BRIGHT) * (1 + TINT * (2 * torch.rand(n, 3, 1, 1, device=device) - 1))
    middle = out.mean((1, 2, 3), keepdim=True)
    out = middle + (out - middle) * each(1 - CONTRAST, 1 + CONTRAST)
    grey = out.mean(1, keepdim=True)
    out = (grey + (out - grey) * each(1 - COLOUR, 1 + COLOUR)).clamp(0, 255)
    if strong:
        dark = some(DARK)
        evening = 255 * (out / 255) ** each(1.2, 2.2) * each(0.35, 0.75)
        out = torch.where(dark, evening, out)
        soft = F.avg_pool2d(F.pad(out, (1, 1, 1, 1), mode="replicate"), 3, 1)
        out = torch.where(some(SOFT), out + (soft - out) * each(0.3, 1), out)
        noise = torch.where(dark, each(3, 12), torch.where(some(NOISE), each(0, 8), torch.zeros_like(dark, dtype=out.dtype)))
        out = out + torch.randn_like(out) * noise
    return out.clamp(0, 255)


def mosaic(pictures, boxes):
    """Each picture becomes the four corners of a mosaic around a random middle: itself and three others of the batch."""
    n, _, h, w = pictures.shape
    device = pictures.device
    x, y = (_between(0.35, 0.65, n, device) * w).long(), (_between(0.35, 0.65, n, device) * h).long()
    out, all_boxes = torch.zeros_like(pictures), [[] for _ in range(n)]
    for corner in range(4):
        order = torch.arange(n, device=device) if corner == 0 else torch.randperm(n, device=device)
        zoom = _between(*MOSAIC_SCALE, n, device)
        # The corner of the strip that points to the middle lies on it.
        right = torch.where(torch.tensor(corner % 2 == 0, device=device), x - w / 2 - zoom * w / 2, x - w / 2 + zoom * w / 2)
        down = torch.where(torch.tensor(corner < 2, device=device), y - h / 2 - zoom * h / 2, y - h / 2 + zoom * h / 2)
        part, moved = move(pictures[order], [boxes[i] for i in order.tolist()], zoom, right, down, torch.zeros(n, dtype=torch.bool, device=device))
        for i in range(n):
            a = (0 if corner % 2 == 0 else int(x[i]), 0 if corner < 2 else int(y[i]),
                 int(x[i]) if corner % 2 == 0 else w, int(y[i]) if corner < 2 else h)
            out[i, :, a[1]:a[3], a[0]:a[2]] = part[i, :, a[1]:a[3], a[0]:a[2]]
            all_boxes[i].append(cut(moved[i], a))
    return out, [torch.cat(b) for b in all_boxes]


def change(pictures, boxes, strong=True, mosaics=0.0):
    """
    @param strong False near the end of a training: only what a camera really shows, mirrored or not
    @param mosaics share of the batches that become mosaics
    """
    n, _, h, w = pictures.shape
    device = pictures.device
    if strong and mosaics and torch.rand(1).item() < mosaics:
        pictures, boxes = mosaic(pictures, boxes)
    zoom = _between(*SCALE, n, device) if strong else torch.ones(n, device=device)
    shift = SHIFT if strong else 0.0
    flip = torch.rand(n, device=device) < FLIP
    pictures, boxes = move(pictures, boxes, zoom, _between(-shift, shift, n, device) * w, _between(-shift, shift, n, device) * h, flip)
    return light(pictures, strong), boxes
