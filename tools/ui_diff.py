# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
"""Compares two runs of tools/ui_regress.sh: ui_diff.py <baseline dir> <check dir> [threshold %] [status bar rows].

Each shot is `adb exec-out screencap` raw output (a header with width, height and format, then RGBA rows). Rows under
the status bar are compared; a page is listed when more than the threshold of them differ (default 0.5 %), with the
first and last differing row, so a moved or redrawn part can be found in the PNGs next to the shots.
"""
import os
import struct
import sys


def read(path):
    with open(path, "rb") as f:
        data = f.read()
    w, h, fmt = struct.unpack_from("<III", data, 0)
    # (Android 8 and later add a colour-space word to the header.)
    header = 16 if len(data) >= 16 + w * h * 4 else 12
    return w, h, data[header:header + w * h * 4]


def compare(a, b, status_rows):
    wa, ha, pa = a
    wb, hb, pb = b
    if (wa, ha) != (wb, hb):
        return None
    stride = wa * 4
    differ = []
    for y in range(status_rows, ha):
        if pa[y * stride:(y + 1) * stride] != pb[y * stride:(y + 1) * stride]:
            differ.append(y)
    return differ, ha - status_rows


def main():
    base, check = sys.argv[1], sys.argv[2]
    threshold = float(sys.argv[3]) if len(sys.argv) > 3 else 0.5
    status = int(sys.argv[4]) if len(sys.argv) > 4 else None
    changed = 0
    for name in sorted(os.listdir(check)):
        if not name.endswith(".raw"):
            continue
        ref = os.path.join(base, name)
        if not os.path.isfile(ref):
            print(f"new      {name[:-4]}")
            continue
        a, b = read(ref), read(os.path.join(check, name))
        # The status bar (its clock and icons change between runs): given, else 6 % of the height.
        r = compare(a, b, status_rows=status if status is not None else a[1] * 6 // 100)
        if r is None:
            print(f"size     {name[:-4]}: {a[0]}x{a[1]} -> {b[0]}x{b[1]}")
            changed += 1
            continue
        differ, rows = r
        share = 100.0 * len(differ) / rows
        if share > threshold:
            print(f"changed  {name[:-4]}: {share:.1f} % of rows, {differ[0]}..{differ[-1]}")
            changed += 1
    print(f"{changed} page(s) look different" if changed else "no page looks different")
    sys.exit(1 if changed else 0)


if __name__ == "__main__":
    main()
