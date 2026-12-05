"""Sample data for the phone store screenshots.

Prints a shared_prefs file for the debug build of the phone app: a workout log
of the last weeks, the rest times and the look. Used by capture.ps1.

Usage: python sample-prefs.py [--rest SECONDS] [--active]
  --rest    the rest time setting (default 90)
  --active  also an open workout with 3 sets, so the timer shows a set number
"""
import argparse
import random
import time

parser = argparse.ArgumentParser()
parser.add_argument("--rest", type=int, default=90)
parser.add_argument("--active", action="store_true")
args = parser.parse_args()

S, M, D = 1000, 60_000, 86_400_000
now = int(time.time() * 1000)
local = time.localtime()
midnight = now - (local.tm_hour * 3600 + local.tm_min * 60 + local.tm_sec) * S
rng = random.Random(7)  # The same numbers each run.


def workout(days_ago, hour, minute, exercises, sets_each, rest=90):
    start = midnight - days_ago * D + hour * 60 * M + minute * M
    end = start
    parts = []
    total = exercises * sets_each
    for i in range(total):
        last = i == total - 1
        long = (i + 1) % sets_each == 0 and not last
        work = 0 if i == 0 else rng.randint(40, 75)
        pause = 0 if last else (rest * 2 if long else rest)
        end += (work + pause) * S
        parts.append(f"{work * S},{pause * S},{1 if long else 0}")
    return f"{start},{end}|" + "|".join(parts)


history = [
    workout(1, 18, 20, 5, 3),
    workout(2, 7, 5, 4, 4, rest=120),
    workout(4, 18, 40, 4, 3, rest=75),
    workout(6, 10, 15, 6, 3),
    workout(8, 18, 10, 5, 4, rest=75),
    workout(9, 7, 30, 4, 3, rest=120),
    workout(11, 19, 0, 5, 3),
    workout(13, 18, 25, 6, 3, rest=105),
    workout(16, 9, 45, 4, 4),
]

lines = [
    '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>',
    "<map>",
    f'    <string name="workout_history">{"&#10;".join(history)}</string>',
    '    <boolean name="asked_notifications" value="true" />',
    f'    <int name="rest_seconds" value="{args.rest}" />',
    '    <int name="long_rest_seconds" value="180" />',
    '    <string name="look_background">GRADIENT</string>',
    '    <int name="look_gradient" value="1" />',
]
if args.active:
    # Three closed sets. The rest of set 4 ended one minute ago, so the next tap opens set 5.
    start = now - 12 * M
    rest_start = now - (args.rest + 60) * S
    closed = "|".join(f"{w * S},{90 * S},0" for w in (0, 52, 47))
    lines.append(
        f'    <string name="workout_active">{start},{49 * S},0,0,{rest_start},{args.rest * S}|{closed}</string>'
    )
lines.append("</map>")
print("\n".join(lines))
