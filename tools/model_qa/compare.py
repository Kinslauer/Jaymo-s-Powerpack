"""Fixed-view, depth-tested comparisons of textured cuboids. All outputs stay under a run directory."""

import hashlib
import json

import cv2 as cv
import numpy as np
from scenes import rot

SIZE = 640
FIT = {
    "front": (0, 0, [-0.4, -0.6, -1]),
    "45 deg": (45, 0, [-0.4, -0.6, -1]),
    "side": (90, 0, [-0.4, -0.6, -1]),
    "back": (180, 0, [-0.4, -0.6, -1]),
}
TEST = {"high 132": (132, 26, [0.9, -0.8, -0.25]), "low -32": (-32, -17, [-0.9, 0.1, -0.6])}


def save(path, data):
    path.write_text(json.dumps(data, indent=2))


def load(path):
    return json.loads(path.read_text())


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write(path, img):
    if not cv.imwrite(str(path), img):
        raise OSError(path)


def render(scene, atlas, view, camera):
    yaw, pitch, light = view
    light = np.array(light) / np.linalg.norm(light)
    V = rot(*np.radians([pitch, yaw]))
    depth = np.full((SIZE, SIZE), np.inf, np.float32)
    rgb = np.zeros((SIZE, SIZE, 3), np.uint8)
    ids = np.zeros((SIZE, SIZE), np.int32)
    for index, b in enumerate(scene, 1):
        O = V @ (np.array(b["origin"]) - camera["center"])
        R = V @ b["matrix"]
        w, h, d = b["size"]
        for name, (corner, dx, dy) in {
            "front": ((0, 0, 0), (w, 0, 0), (0, h, 0)),
            "back": ((w, 0, d), (-w, 0, 0), (0, h, 0)),
            "left": ((w, 0, 0), (0, 0, d), (0, h, 0)),
            "right": ((0, 0, d), (0, 0, -d), (0, h, 0)),
            "top": ((0, 0, d), (w, 0, 0), (0, 0, -d)),
            "bottom": ((0, h, 0), (w, 0, 0), (0, 0, d)),
        }.items():
            if name not in b["uv"]:
                continue
            A = O + R @ (np.array(b["pos"]) + corner)
            E = R @ np.array([dx, dy]).T
            normal = -np.cross(E[:, 0], E[:, 1])
            if normal[2] >= -1e-8:
                continue
            normal /= np.linalg.norm(normal)
            P = E[:2] * camera["scale"]
            p = A[:2] * camera["scale"] + SIZE / 2
            points = p + np.array([[0, 0], [0, 1], [1, 0], [1, 1]]) @ P.T
            if points.min() < 1 or points.max() > SIZE - 1:
                raise ValueError("Clipped box " + b["name"] + ". Re-baseline at a wider fixed scale.")
            x, y = np.floor(points.min(axis=0)).astype(int)
            r, s = np.ceil(points.max(axis=0)).astype(int)
            yy, xx = np.mgrid[y:s, x:r]
            u, v = (np.linalg.inv(P) @ (np.stack((xx.ravel(), yy.ravel())) + 0.5 - p[:, None])).reshape(
                2, s - y, r - x
            )
            u = u.round(8)
            v = v.round(8)
            Z = A[2] + E[2, 0] * u + E[2, 1] * v
            valid = (u >= 0) & (u < 1) & (v >= 0) & (v < 1) & (Z < depth[y:s, x:r])
            a, b0, W, H = b["uv"][name]
            U = np.floor(a + u[valid] * W).astype(int)
            Vtex = np.floor(b0 + v[valid] * H).astype(int)
            if (
                (U < 0).any()
                or (U >= atlas.shape[1]).any()
                or (Vtex < 0).any()
                or (Vtex >= atlas.shape[0]).any()
            ):
                raise ValueError("UV outside texture: " + b["name"])
            color = atlas[Vtex, U]
            opaque = color[:, 3] > 0
            Y, X = np.where(valid)
            Y = Y[opaque] + y
            X = X[opaque] + x
            rgb[Y, X] = (color[opaque, :3] * (0.69 + 0.31 * max(0, normal @ light))).astype(np.uint8)
            depth[Y, X] = Z[valid][opaque]
            ids[Y, X] = index
    return rgb, depth, ids


def obb(b):
    R = np.array(b["matrix"])
    half = np.array(b["size"]) / 2
    length = np.linalg.norm(R, axis=0)
    return np.array(b["origin"]) + R @ (np.array(b["pos"]) + half), R.T / length[:, None], half * length


def contacts(scene):
    # Separating axis test for orthogonal boxes. Separate names can share intentional joints.
    B = [obb(b) for b in scene]
    out = set()
    centers = np.array([c for c, _, _ in B])
    extents = np.array([h @ np.abs(A) for _, A, h in B])
    for i, (c, A, h) in enumerate(B):
        near = np.all(np.abs(centers[:i] - c) < extents[:i] + extents[i], axis=1)
        for j in np.flatnonzero(near):
            e, F, k = B[j]
            names = sorted((scene[i]["name"], scene[j]["name"]))
            if names[0] == names[1] or np.linalg.norm(c - e) > np.linalg.norm(h) + np.linalg.norm(k):
                continue
            axes = np.vstack([A, F, np.cross(A[:, None], F[None, :]).reshape(-1, 3)])
            lengths = np.linalg.norm(axes, axis=1)
            axes = axes[lengths > 1e-7] / lengths[lengths > 1e-7, None]
            if (np.abs(axes @ A.T) @ h + np.abs(axes @ F.T) @ k - np.abs(axes @ (c - e))).min() > 0.015:
                out.add(" / ".join(names))
    return out


def edge(mask):
    e = np.zeros_like(mask)
    cv.drawContours(e, cv.findContours(mask, cv.RETR_LIST, cv.CHAIN_APPROX_NONE)[0], -1, 255, 1)
    return e


def distances(a, b):
    return cv.distanceTransform(255 - b, cv.DIST_L2, cv.DIST_MASK_PRECISE)[a > 0]


def evaluate(dst, ref, cur, scene, has_depth=True):
    dst.mkdir(parents=True)
    a, da, _ia = ref
    b, db, ib = cur
    A, B = np.isfinite(da), np.isfinite(db)
    if not A.any() or not B.any():
        raise ValueError("Empty render")
    for mask in A, B:
        if mask[0].any() or mask[-1].any() or mask[:, 0].any() or mask[:, -1].any():
            raise ValueError("Silhouette touches frame border")
    both = A & B
    ma, mb = [m.astype(np.uint8) * 255 for m in (A, B)]
    ea, eb = edge(ma), edge(mb)
    errors = np.r_[distances(ea, eb), distances(eb, ea)]
    dz = np.zeros_like(da)
    dz[both] = np.abs(da[both] - db[both])
    color = cv.absdiff(a, b).max(axis=2)
    heat = np.maximum(color, np.minimum(dz * 80, 255)).astype(np.uint8)
    heat[A ^ B] = 255
    heatmap = cv.applyColorMap(heat, cv.COLORMAP_INFERNO)
    heatmap[heat == 0] = (29, 22, 18)
    overlay = np.full_like(a, (29, 22, 18))
    overlay[both] = (82, 73, 61)
    overlay[A & ~B] = (90, 95, 255)
    overlay[B & ~A] = (212, 231, 47)
    overlay[(ea > 0) & (eb > 0)] = (195, 184, 164)
    changed = heat >= 8
    common = {
        "iou": round(float(both.sum() / (A | B).sum()), 8),
        "contour_mean_px": round(float(errors.mean()), 4),
        "contour_p95_px": round(float(np.percentile(errors, 95)), 4),
        "contour_max_px": round(float(errors.max()), 4),
        "depth_max_units": round(float(dz.max()), 4),
        "changed_px": int(changed.sum()),
        "missing_px": int((A & ~B).sum()),
        "extra_px": int((B & ~A).sum()),
        "components_delta": cv.connectedComponents(mb)[0] - cv.connectedComponents(ma)[0],
    }
    for label, R, M, D in [("reference", a, ma, da), ("candidate", b, mb, db)]:
        write(dst / (label + ".png"), R)
        write(dst / (label + "_mask.png"), M)
        if has_depth:
            np.save(dst / (label + "_depth.npy"), D)
    write(dst / "contours.png", overlay)
    crops = []
    regions = cv.findContours(
        cv.dilate(changed.astype(np.uint8), np.ones((13, 13), np.uint8)),
        cv.RETR_EXTERNAL,
        cv.CHAIN_APPROX_SIMPLE,
    )[0]
    for idx, region in enumerate(sorted(regions, key=cv.contourArea, reverse=True)[:3]):
        x, y, w, h = cv.boundingRect(region)
        size = min(*A.shape, max(w, h, 42) + 16)
        x = max(0, min(A.shape[1] - size, x + w // 2 - size // 2))
        y = max(0, min(A.shape[0] - size, y + h // 2 - size // 2))
        roi = np.s_[y : y + size, x : x + size]
        cv.rectangle(heatmap, (x, y), (x + size - 1, y + size - 1), (170, 240, 255), 2)
        pair = np.hstack([cv.resize(im[roi], (320, 320), interpolation=cv.INTER_NEAREST) for im in (a, b)])
        write(dst / f"crop_{idx}.png", pair)
        hist = np.bincount(ib[roi][changed[roi]], minlength=len(scene) + 1)
        names = [scene[j - 1]["name"] for j in np.argsort(-hist) if j and hist[j]]
        crops.append({"box": [x, y, size, size], "parts": list(dict.fromkeys(names))[:4]})
    if not has_depth:
        common.pop("depth_max_units")
    common["regions"] = crops
    write(dst / "heatmap.png", heatmap)
    return common, [a, b, overlay, heatmap]


def title(img, text, xy, sz=0.55, col=(226, 221, 206)):
    cv.putText(img, text, xy, cv.FONT_HERSHEY_SIMPLEX, sz, col, 1, cv.LINE_AA)


def sheet(path, rows, caption):
    board = np.full((106 + len(rows) * 248, 1190, 3), (29, 22, 18), np.uint8)
    title(board, caption, (22, 32), 0.76, (230, 242, 113))
    title(
        board,
        "Coral = missing    Cyan = extra    Heat = colour or depth change    Box = enlarged crop on disk",
        (22, 59),
        0.49,
    )
    for j, col in enumerate(["REFERENCE", "CANDIDATE", "SILHOUETTE", "DIFFERENCE"]):
        title(board, col, (209 + j * 246, 91), 0.52)
    for i, (view, m, images) in enumerate(rows):
        y = 102 + i * 248
        title(board, view.upper(), (20, y + 42), 0.65)
        for k, msg in enumerate(
            [
                f"IoU   {m['iou']:.4f}",
                f"Mean   {m['contour_mean_px']:.2f} px",
                f"Max   {m['contour_max_px']:.1f} px",
                f"Changed   {m['changed_px']}",
            ]
        ):
            title(board, msg, (20, y + 85 + k * 28), 0.49)
        for j, img in enumerate(images):
            x = 196 + j * 246
            h, w = img.shape[:2]
            f = 238 / max(h, w)
            W, H = max(1, round(w * f)), max(1, round(h * f))
            top = y + (238 - H) // 2
            left = x + (238 - W) // 2
            board[top : top + H, left : left + W] = cv.resize(img, (W, H), interpolation=cv.INTER_AREA)
    write(path, board)


def frame(scene):
    # Fit once to a sphere enclosing the reference, never to a candidate.
    points = []
    for box in scene:
        c, A, h = obb(box)
        extent = h @ np.abs(A)
        points.extend([c - extent, c + extent])
    center = (np.min(points, axis=0) + np.max(points, axis=0)) / 2
    radius = np.linalg.norm(points - center, axis=1).max()
    return {"scale": float(SIZE * 0.43 / radius), "center": center.tolist(), "size": SIZE}
