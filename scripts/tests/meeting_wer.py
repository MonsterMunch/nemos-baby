#!/usr/bin/env python3
"""Compute word error rate for a supplied ASR transcript and reference script.
Speaker labels and punctuation are excluded; DER requires real timed audio labels."""
import re
import sys
from pathlib import Path

def words(text):
    text = re.sub(r"(?im)^\s*speaker\s+\d+\s*:\s*", "", text)
    return re.findall(r"\b[\w']+\b", text.casefold())

def wer(reference, actual):
    if not reference:
        raise ValueError("Reference must contain speech")
    row = list(range(len(actual) + 1))
    for i, a in enumerate(reference, 1):
        next_row = [i]
        for j, b in enumerate(actual, 1):
            next_row.append(min(row[j] + 1, next_row[-1] + 1, row[j - 1] + (a != b)))
        row = next_row
    return row[-1] / len(reference)

if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("Usage: meeting_wer.py reference.txt actual.txt")
    reference, actual = [words(Path(p).read_text(encoding="utf-8")) for p in sys.argv[1:]]
    print(f"WER: {wer(reference, actual):.2%} ({len(reference)} reference words)")
