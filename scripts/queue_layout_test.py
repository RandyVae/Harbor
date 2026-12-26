"""Check an empty Harbor queue in English or Simplified Chinese.

Run on UIAutomator XML snapshots from normal and 200% font sizes in both
orientations, e.g. adb exec-out uiautomator dump /dev/tty > queue.xml
then python3 scripts/queue_layout_test.py queue.xml.
"""

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))


def check(snapshot):
    xml = snapshot.read_text().split("</hierarchy>")[0] + "</hierarchy>"
    root = ET.fromstring(xml).find("node")
    left, top, right, bottom = bounds(root)
    texts = {node.get("text"): node for node in root.iter("node")}
    values = "values-zh-rCN" if "下载队列" in texts else "values"
    res = Path(__file__).resolve().parents[1] / "app/src/main/res"
    strings = ET.parse(res / values / "strings.xml")

    def label(key):
        text = strings.find(f"./string[@name='{key}']").text.replace("\\'", "'")
        assert text in texts, f"{snapshot}: missing or covered label {text}"
        box = bounds(texts[text])
        x1, y1, x2, y2 = box
        assert left < x1 < x2 < right and top < y1 < y2 < bottom, (
            f"{snapshot}: clipped label {text} {box}"
        )
        return box

    filters = [label(key) for key in ("all", "status_downloading", "status_canceled", "status_completed")]
    title = label("you_ll_find_your_downloads_here")
    hint = label("download_hint")
    assert max(box[3] for box in filters) <= title[1] and title[3] <= hint[1], (
        f"{snapshot}: queue text overlaps filters or title"
    )
    print(f"PASS {snapshot.name}")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit("Supply at least one UIAutomator XML snapshot")
    for filename in sys.argv[1:]:
        check(Path(filename))
