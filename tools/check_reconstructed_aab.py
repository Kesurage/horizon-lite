#!/usr/bin/env python3
"""Compare a reconstructed unsigned AAB with its original Gradle bundle."""
import argparse
from pathlib import Path
from zipfile import ZipFile

from prepare_aab_template import DEBUG_PREFIX, entries, sha256


def check(original_path, reconstructed_path):
    with ZipFile(original_path) as original, ZipFile(reconstructed_path) as reconstructed:
        expected = {name for name in entries(original) if not name.startswith(DEBUG_PREFIX)}
        actual = entries(reconstructed)
        if actual != expected:
            raise ValueError(f"Bundle entries differ: missing={sorted(expected - actual)}, "
                             f"unexpected={sorted(actual - expected)}")
        for name in sorted(expected):
            if (original.getinfo(name).file_size != reconstructed.getinfo(name).file_size
                    or sha256(original, name) != sha256(reconstructed, name)):
                raise ValueError(f"Bundle entry differs: {name}")
    print(f"Verified {len(expected)} unchanged AAB entries (excluding optional native debug symbols)")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path)
    parser.add_argument("reconstructed", type=Path)
    args = parser.parse_args()
    check(args.original, args.reconstructed)
