#!/usr/bin/env python3
"""Recompress a JAR with Zopfli without changing its class or resource data."""
import binascii
import os
import struct
import sys
import tempfile
import zipfile
import zlib

import zopfli.zlib

ITERATIONS = 100


def timestamp(info):
    y, m, d, h, minute, second = info.date_time
    y = min(max(y, 1980), 2107)
    return ((h << 11) | (minute << 5) | (second // 2),
            ((y - 1980) << 9) | (m << 5) | d)


def compress(path):
    before = os.path.getsize(path)
    fd, temp = tempfile.mkstemp(prefix=".nmpf-lib-", suffix=".jar",
                                 dir=os.path.dirname(path) or ".")
    os.close(fd)
    entries = []
    try:
        with zipfile.ZipFile(path) as source, open(temp, "wb") as out:
            for info in source.infolist():
                if info.is_dir() or info.filename.upper() == "META-INF/MANIFEST.MF":
                    continue
                name = info.filename.encode("utf-8")
                data = source.read(info.filename)
                wrapped = zopfli.zlib.compress(
                    data, numiterations=ITERATIONS, blocksplitting=True)
                packed = wrapped[2:-4]
                if zlib.decompress(packed, -15) != data:
                    raise RuntimeError("Compression check failed: " + info.filename)
                crc = binascii.crc32(data) & 0xffffffff
                tm, dt = timestamp(info)
                flags = 0x800 if any(b >= 128 for b in name) else 0
                offset = out.tell()
                out.write(struct.pack("<IHHHHHIIIHH", 0x04034B50, 20, flags, 8,
                                      tm, dt, crc, len(packed), len(data), len(name), 0))
                out.write(name)
                out.write(packed)
                entries.append((name, info, crc, len(packed), len(data),
                                tm, dt, flags, offset))

            central = out.tell()
            for name, info, crc, packed_size, size, tm, dt, flags, offset in entries:
                version = (info.create_system << 8) | 20
                out.write(struct.pack("<IHHHHHHIIIHHHHHII", 0x02014B50, version, 20,
                                      flags, 8, tm, dt, crc, packed_size, size,
                                      len(name), 0, len(info.comment), 0,
                                      info.internal_attr, info.external_attr, offset))
                out.write(name)
                out.write(info.comment)

            central_size = out.tell() - central
            if len(entries) > 0xffff or central > 0xffffffff or central_size > 0xffffffff:
                raise RuntimeError("JAR exceeds classic ZIP limits")
            out.write(struct.pack("<IHHHHIIH", 0x06054B50, 0, 0, len(entries),
                                  len(entries), central_size, central, 0))

        with zipfile.ZipFile(temp) as check:
            bad = check.testzip()
            if bad:
                raise RuntimeError("Invalid JAR entry: " + bad)
            for name in check.namelist():
                check.read(name)
        os.replace(temp, path)
    except Exception:
        if os.path.exists(temp):
            os.remove(temp)
        raise

    after = os.path.getsize(path)
    print("{}: {:,} -> {:,} bytes ({:.1f}% smaller)".format(
        path, before, after, (before - after) * 100 / before))


if __name__ == "__main__":
    if len(sys.argv) != 2 or not os.path.isfile(sys.argv[1]):
        raise SystemExit("Usage: compress_jar.py <jar-file>")
    compress(sys.argv[1])
