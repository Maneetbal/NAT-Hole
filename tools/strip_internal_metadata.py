#!/usr/bin/env python3
"""Strip non-runtime metadata from ProGuard-repackaged implementation classes."""
import copy
import os
import struct
import sys
import tempfile
import zipfile

REMOVABLE = {b"Exceptions", b"Signature", b"InnerClasses"}
MAGIC = 0xCAFEBABE


def u2(data, offset):
    return struct.unpack_from(">H", data, offset)[0]


def u4(data, offset):
    return struct.unpack_from(">I", data, offset)[0]


def strip_class(data):
    if len(data) < 10 or u4(data, 0) != MAGIC:
        raise ValueError("Invalid class file")

    cp_count = u2(data, 8)
    pos = 10
    utf8 = {}
    index = 1

    while index < cp_count:
        tag = data[pos]
        pos += 1
        if tag == 1:
            length = u2(data, pos)
            pos += 2
            utf8[index] = data[pos:pos + length]
            pos += length
        elif tag in (3, 4):
            pos += 4
        elif tag in (5, 6):
            pos += 8
            index += 1
        elif tag in (7, 8, 16, 19, 20):
            pos += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            pos += 4
        elif tag == 15:
            pos += 3
        else:
            raise ValueError("Unknown constant-pool tag: {}".format(tag))
        index += 1

    pool_end = pos
    pos += 6
    interfaces = u2(data, pos)
    pos += 2 + interfaces * 2
    removed = 0

    def read_members(offset):
        nonlocal removed
        count = u2(data, offset)
        offset += 2
        result = bytearray(struct.pack(">H", count))

        for _ in range(count):
            header = data[offset:offset + 6]
            offset += 6
            attr_count = u2(data, offset)
            offset += 2
            kept = []

            for _ in range(attr_count):
                start = offset
                name_index = u2(data, offset)
                length = u4(data, offset + 2)
                offset += 6 + length
                if utf8.get(name_index) in REMOVABLE:
                    removed += 1
                else:
                    kept.append(data[start:offset])

            result.extend(header)
            result.extend(struct.pack(">H", len(kept)))
            for attribute in kept:
                result.extend(attribute)

        return offset, bytes(result)

    pos, fields = read_members(pos)
    pos, methods = read_members(pos)

    attr_count = u2(data, pos)
    pos += 2
    kept = []
    for _ in range(attr_count):
        start = pos
        name_index = u2(data, pos)
        length = u4(data, pos + 2)
        pos += 6 + length
        if utf8.get(name_index) in REMOVABLE:
            removed += 1
        else:
            kept.append(data[start:pos])

    if pos != len(data):
        raise ValueError("Malformed class file: trailing or missing bytes")

    output = bytearray(data[:pool_end])
    output.extend(data[pool_end:pool_end + 6])
    output.extend(struct.pack(">H", interfaces))
    output.extend(data[pool_end + 8:pool_end + 8 + interfaces * 2])
    output.extend(fields)
    output.extend(methods)
    output.extend(struct.pack(">H", len(kept)))
    for attribute in kept:
        output.extend(attribute)

    return bytes(output), removed


def compress_metadata(path):
    before = os.path.getsize(path)
    directory = os.path.dirname(os.path.abspath(path))
    fd, temporary = tempfile.mkstemp(prefix=".nmpf-metadata-", suffix=".jar", dir=directory)
    os.close(fd)
    removed = 0
    changed = 0

    try:
        with zipfile.ZipFile(path, "r") as source, zipfile.ZipFile(
            temporary, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9
        ) as target:
            target.comment = source.comment
            for info in source.infolist():
                data = source.read(info.filename)
                name = info.filename
                # ProGuard's -repackageclasses moves implementation classes to the
                # archive root. Keep every attribute on the published API classes.
                if "/" not in name and name.endswith(".class") and name != "module-info.class":
                    data, count = strip_class(data)
                    if count:
                        removed += count
                        changed += 1
                target.writestr(copy.copy(info), data)

        with zipfile.ZipFile(temporary, "r") as check:
            bad = check.testzip()
            if bad:
                raise RuntimeError("Corrupt JAR entry: " + bad)
            for name in check.namelist():
                check.read(name)

        os.replace(temporary, path)
    except Exception:
        if os.path.exists(temporary):
            os.remove(temporary)
        raise

    after = os.path.getsize(path)
    print("Stripped {} metadata attributes from {} internal classes: {:,} -> {:,} bytes".format(
        removed, changed, before, after))


if __name__ == "__main__":
    if len(sys.argv) != 2 or not os.path.isfile(sys.argv[1]):
        raise SystemExit("Usage: strip_internal_metadata.py <jar-file>")
    compress_metadata(sys.argv[1])
