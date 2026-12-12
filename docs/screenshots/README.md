# Screenshots

The README gallery shows nine v1.5.1 screens in a 3 × 3 grid, all real phone captures. The captures go in
[`raw/`](raw/). [`scripts/frame_screenshots.py`](../../scripts/frame_screenshots.py) writes the framed PNGs that both
READMEs embed to [`framed/`](framed/).

| # | File | Screen | What it shows |
|---|---|---|---|
| 1 | `01-now` | Now tab | *Continue listening* card with time left, the *Today* daily goal ring and streak, *On your desk* |
| 2 | `02-library` | Library tab | Covers, status filters (*Reading*, *Up Next*, *Finished*), *New shelf*, the mini-player |
| 3 | `03-journal` | Journal tab | Current and longest streak, listening and reading time, daily goal, *Bookmarks & Quotes*, the *Activity* calendar |
| 4 | `04-reader-paper` | Reader · Paper | Literata, the highlighted sentence, the compact page row `‹ x ───●─── x / y`, the listening bar |
| 5 | `05-reader-black` | Reader · Black | AMOLED black, the brightness strip with the v1.5.1 vector sun toggle on Auto, the page row |
| 6 | `06-contents` | Contents sheet | *Chapters*, *Bookmarks* and *Quotes* tabs over the EPUB's own nested, expandable table of contents |
| 7 | `07-voice-cast` | Voice cast | *Multi-voice*, *Single voice*, *Use default*; *Skip spoken character names*; one voice per character with gender, age and line badges |
| 8 | `08-listening` | Listening sheet | *Quality* or *Eco*, voice picker, *Multi-voice* or *Single voice*, *Voice cast* count, speed, sleep timer |
| 9 | `09-quotes` | Bookmarks & Quotes | Saved quotes with their notes and dates |

When `raw/` has no capture for a screen, the script draws a wireframe instead. The wireframe uses the app's own
palettes and bundled fonts and carries a **WIREFRAME** ribbon, so the gallery keeps its shape. Every screen in the
list has a wireframe. Today all nine screens are real captures.

## Capturing

Turn on USB debugging and connect the phone. Set up each screen as described, then run its command from the
repository root. Use a book you are free to show, such as one from Project Gutenberg.

1. **Now** tab with a book in progress: the *Continue listening* card, the *Today* goal ring and *On your desk*:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/01-now.png
   ```

2. **Library** tab as covers, the *All* filter selected, a book playing in the mini-player:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/02-library.png
   ```

3. **Journal** tab: streaks, listening and reading time, daily goal and the *Activity* calendar:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/03-journal.png
   ```

4. **Reader, Paper theme**, playing, controls shown. The highlighted sentence, the page row and the listening bar
   must be visible:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/04-reader-paper.png
   ```

5. **Reader, Black theme**, playing, controls shown, the brightness strip open with the sun toggle on Auto:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/05-reader-black.png
   ```

6. **Contents** sheet: in the reader, tap Contents and stay on the *Chapters* tab. Use a book with a nested table
   of contents, such as a play, and expand part of it:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/06-contents.png
   ```

7. **Voice cast** of a play (for example *Hamlet*), after it has been analyzed: Listening → Voice cast:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/07-voice-cast.png
   ```

8. **Listening sheet**: in the reader, tap the Quality chip:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/08-listening.png
   ```

9. **Journal → Bookmarks & Quotes** with two or three saved quotes and their notes:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/09-quotes.png
   ```

Keep the file names, because the script finds each capture by its name. If a `.png` and a `.webp` share a name,
the `.png` is used, so delete the old `.webp` when you replace it. `python3 scripts/frame_screenshots.py --list`
prints this list, marks each screen as a capture or a wireframe, and ends with the count of each.

## Framing

Needs Python 3 and Pillow (`pip install Pillow`):

```bash
python3 scripts/frame_screenshots.py --crop-top 130 --crop-bottom 140
```

`--crop-top` and `--crop-bottom` cut the status bar and the navigation bar from real captures. Both are in capture
pixels. The values 130 and 140 fit a **1220 × 2712** display with 3-button navigation: the status bar ends at row
129 and the navigation bar starts at row 2572. Rows 130 to 2571 are kept, so no system bar is left in the frame.
For another phone, open one capture and measure both bars. Wireframes are never cropped.

Each output is a 564 × 1047 PNG, or 564 × 1050 for a wireframe. The screen is 476 px wide, in an Ink (`#1E1B18`)
phone frame with a light rim, over a soft Ink shadow on a transparent background. It reads well on GitHub's light
and dark pages. Other options:

| Option | Effect |
|---|---|
| `--only 04-reader-paper 08-listening` | frame just these screens |
| `--caption en` / `--caption tr` | write the screen's title and subtitle under the phone, on a card, saved as `<name>-en.png` / `<name>-tr.png` |
| `--card paper` / `--card ink` | lay the phone on a Paper (`#F5F0E7`) or Ink (`#221E19`) card |
| `--no-placeholders` | skip screens that have no capture |
| `--colors 0` | keep full colour instead of a 256-colour palette |

`python3 scripts/frame_screenshots.py --help` lists every option.

## Embedding

Both READMEs use a 3 × 3 table. Each image is set to `width="260"` and has a two-line caption:

```html
<td align="center" valign="top" width="33%"><img src="docs/screenshots/framed/04-reader-paper.png" width="260" alt="…"><br><sub><b>Reader · Paper</b><br>Literata, highlighted sentence, page scrubber</sub></td>
```

The captions are the titles and subtitles in the script's manifest. In `README.tr.md` captions, use the Turkish UI
names from `app/src/main/res/values-tr/strings.xml`.
