# Screenshots

The framed PNGs in this folder are the README gallery. The phone captures they come from are in [`raw/`](raw/).

| File | Screen |
|---|---|
| `01-now.png` | Now: continue listening, today’s goal, On your desk |
| `02-library.png` | Library: covers, status filters, mini-player |
| `03-reader.png` | Reader: the spoken sentence highlighted, listening dock |
| `04-quotes.png` | Journal → Bookmarks & Quotes |
| `05-pronunciation.png` | Settings → Pronunciation dictionary |
| `06-backup.png` | Settings → General → Backup and restore |

## Updating them

1. Capture the screen on a phone, for example:

   ```bash
   adb exec-out screencap -p > docs/screenshots/raw/03-reader.png
   ```

   Keep the `NN-name` prefix: the number sets the gallery order, and the framed file keeps the same name.
2. Frame every capture in `raw/` (needs Python 3 and Pillow, `pip install Pillow`):

   ```bash
   python3 scripts/frame_screenshots.py --crop-top 96 --crop-bottom 96
   ```

   `--crop-top` and `--crop-bottom` remove the status bar and the gesture bar, in source pixels; 96 suits a
   900 × 2000 capture. Scale them for other resolutions, or use `0` to keep the whole screen.
3. Check the result: each file should be 540 px wide and well under 100 KB.

The defaults draw the Paper card (`#F5F0E7`), a hairline in Paper `outline` (`#857C70`) and an ink shadow
(`#231F1A`), and quantize to 256 colours. `python3 scripts/frame_screenshots.py --help` lists every option.

## Embedding

Both READMEs use a 3 × 2 table, each image at `width="260"` with a two-line caption:

```html
<td align="center" width="33%"><img src="docs/screenshots/03-reader.png" width="260" alt="…"><br><sub><b>Reader</b><br>The sentence you hear, highlighted</sub></td>
```

Use the Turkish UI names from `app/src/main/res/values-tr/strings.xml` in `README.tr.md` captions.
