"""Render a badge from the paginated GitHub Releases API response."""

import argparse
import json
from pathlib import Path


def count_downloads(pages):
    total = 0
    for page in pages:
        for release in page:
            if release["draft"]:
                continue
            version = release["tag_name"].removeprefix("v")
            filename = f"ExileUtilities-{version}.jar"
            for asset in release["assets"]:
                if asset["name"] == filename:
                    total += int(asset["download_count"])
    return total


def render_badge(count):
    value = f"{count:,}" if count is not None else "Updating"
    left = 79
    right = max(35, len(value) * 7 + 12)
    width = left + right
    colour = "#238636" if count is not None else "#6e7781"
    label = f"Downloads: {value}"
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="20" role="img" aria-label="{label}">
  <title>{label}</title>
  <clipPath id="rounded"><rect width="{width}" height="20" rx="3"/></clipPath>
  <g clip-path="url(#rounded)">
    <rect width="{left}" height="20" fill="#424a53"/>
    <rect x="{left}" width="{right}" height="20" fill="{colour}"/>
  </g>
  <g fill="#fff" font-family="Verdana,Arial,sans-serif" font-size="11" text-anchor="middle">
    <text x="{left / 2}" y="14">Downloads</text>
    <text x="{left + right / 2}" y="14">{value}</text>
  </g>
</svg>
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("releases", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    total = count_downloads(json.loads(args.releases.read_text(encoding="utf-8")))
    args.output.write_text(render_badge(total), encoding="utf-8")
    print(f"Mod JAR downloads across published releases: {total}")


if __name__ == "__main__":
    main()
