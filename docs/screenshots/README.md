# Screenshots

The README gallery shows six v1.5.1 screens. Phone captures go in [`raw/`](raw/). The framed PNGs that both READMEs
embed are written to [`framed/`](framed/) by [`scripts/frame_screenshots.py`](../../scripts/frame_screenshots.py).

| # | File | Screen | Source today |
|---|---|---|---|
| 1 | `01-library` | Library: covers, status filters, mini-player | capture (v1.3 Night) |
| 2 | `02-reader-paper` | Reader in Paper: highlighted sentence, compact page row `‹ x ───●─── x / y`, listening bar | **wireframe** |
| 3 | `03-reader-black` | Reader in AMOLED Black: brightness strip with the v1.5.1 sun toggle | **wireframe** |
| 4 | `04-voice-cast` | Voice cast: one voice per character, gender/age badges, *Skip spoken character names* | **wireframe** |
| 5 | `05-listening` | Listening sheet: Quality/Eco, voice, voice mode, voice cast, speed, sleep timer | **wireframe** |
| 6 | `06-quotes` | Journal → Bookmarks & Quotes | capture (v1.3 Night) |

A screen with no capture in `raw/` is drawn as a wireframe from the app's own palettes and bundled fonts, and
marked with a **WIREFRAME** ribbon, so the gallery keeps its shape. Drop in a real capture and frame again; the
ribbon goes away by itself.

## Capturing

Connect the phone with USB debugging on, set up each screen as described, then run its command from the repository
root. Use a book you are free to show, such as one from Project Gutenberg.

1. **Library** tab, a few books with covers, the mini-player showing:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/01-library.png
   ```

2. **Reader, Paper theme**, playing, controls shown (highlight, page row and listening bar visible):

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/02-reader-paper.png
   ```

3. **Reader, Black theme**, controls shown, brightness strip expanded with the sun on Auto:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/03-reader-black.png
   ```

4. **Voice cast** of a play (for example *Hamlet*): Listening → Voice cast:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/04-voice-cast.png
   ```

5. **Listening sheet**: in the reader, tap the Quality chip:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/05-listening.png
   ```

6. **Journal → Bookmarks & Quotes** with two or three saved quotes:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/06-quotes.png
   ```

Keep the file names: the script finds each capture by name. A `.png` wins over an older `.webp` of the same name,
so delete the `.webp` when you replace it. `python3 scripts/frame_screenshots.py --list` prints this list and shows
which screens still use a wireframe.

## Framing

Needs Python 3 and Pillow (`pip install Pillow`):

```bash
python3 scripts/frame_screenshots.py --crop-top 96 --crop-bottom 96
```

`--crop-top` and `--crop-bottom` remove the status bar and the gesture bar from real captures, in capture pixels;
96 suits a 900 × 2000 capture. Scale them for other resolutions. Wireframes are never cropped.

Each output is a 564 × 1050 PNG: the screen at 476 px wide in an Ink (`#1E1B18`) phone frame with a light rim, over
a soft Ink shadow on a transparent background, so it sits well on GitHub's light and dark pages. Other options:

| Option | Effect |
|---|---|
| `--only 02-reader-paper 05-listening` | frame just these screens |
| `--caption en` / `--caption tr` | write the screen's title and subtitle under the phone, on a card; saved as `<name>-en.png` / `<name>-tr.png` |
| `--card paper` / `--card ink` | lay the phone on a Paper (`#F5F0E7`) or Ink (`#221E19`) card |
| `--no-placeholders` | skip screens that have no capture |
| `--colors 0` | keep full colour instead of a 256-colour palette |

`python3 scripts/frame_screenshots.py --help` lists every option.

## Embedding

Both READMEs use a 3 × 2 table, each image at `width="260"` with a two-line caption:

```html
<td align="center" width="33%"><img src="docs/screenshots/framed/02-reader-paper.png" width="260" alt="…"><br><sub><b>Reader · Paper</b><br>The sentence you hear, highlighted</sub></td>
```

Use the Turkish UI names from `app/src/main/res/values-tr/strings.xml` in `README.tr.md` captions.
