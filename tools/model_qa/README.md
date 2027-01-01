# Multi-view model review

Run from the repository root with Python 3.13. Keep the environment and review folders outside the checkout.
No game launch is needed.

```powershell
$qa = "$HOME/model-reviews"
python -m venv "$qa/.venv"
$py = "$qa/.venv/Scripts/python.exe"
& $py -m pip install -r tools/model_qa/requirements.txt
& $py -B -m unittest discover -s tools/model_qa
& $py -B tools/model_qa/qa.py list
```

## Review a change

1. Choose the target and record the intended silhouette, proportions and attachment points. Use an approved
   model as the reference when available. Otherwise use the existing asset to track regressions, or the first
   approved blockout for a new model. Set a limit before editing (default three rounds). Use a fresh directory
   per model, form and pose. For animations include transition frames and extremes at fixed times.
2. Freeze the reference before editing. The built-in renderer fits a 640 px orthographic frame once.
   Keep the camera, scale, pose, resolution, materials and lighting consistent except for intended edits.
3. Run check after **every** source revision. Describe the change and why. Review diagnostic.png and
   metrics.json before deciding what to fix. Inspect at most one additional combined crop per round.
4. Fix geometry, pivots or textures at source. Never move the camera, trim a mask or hide a part to
   improve scores. Compare the targeted region and check worse_views for regressions elsewhere. Stop
   at the limit and document unresolved issues. Keep the run directory with its snapshots and notes.
5. Only advance after the intended result improves and all other differences are explained. Run final
   once on the frozen candidate. Inspect both reserved views under different lights and record the verdict
   alongside the run. A failure here reopens the work. Reserve fresh unseen views for any further tuning.

```powershell
$run = "$qa/dragonblood-first-pass"
& $py -B tools/model_qa/qa.py baseline $run face:k:dragonblood:0 --limit 3
# Edit the source, then repeat this command with a specific note for each revision.
& $py -B tools/model_qa/qa.py check $run --note "Reattached the left horn tip at its base."
& $py -B tools/model_qa/qa.py final $run
```

When deliberately departing from the reference, replace the last command with, for example,
`& $py -B tools/model_qa/qa.py final $run --accept-change "Longer horns requested. Both bases still attached."`
The reason is saved. Differences still return exit code 1, including on final. Code 0 means a successful
setup or match within thresholds. Code 2 indicates invalid input or a blocked review step. A match alone
does not establish artistic quality. For a redesign, judge improvement against the brief.

## Inputs

- `list` prints heritage face IDs and textures. Use `face:k:dragonblood:0` for the first Dragonblood form.
- Use `bio:seamed:0`, `bio:brassbound:1` or `bio:opaline:2` for Bio-built stages indexed from zero.
  The expanded generator also supports Dreadplate and Hearthwoven. Use `--repo PATH` on baseline
  or check to read a different trusted checkout. The Bio-built adapter executes that checkout's generator.
- Use `item:<path to a .json model>` (for example `item:kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/kanabo/iron_kanabo.json`)
  for a Minecraft JSON block or item model of box elements: its parents and textures are read from the same assets
  folder. Rotated face UVs are refused. The views show the model as it lies, not as held.
- Use a path like `art/android_mech.bbmodel` for supported Blockbench cuboids with an embedded texture
  and per-face UVs. The renderer uses rest transforms. Offline mannequins and Bio-built poses approximate
  game rendering. Check animated behavior, skin tints, shaders and emissive effects separately.
- For other geometry, animated poses or renderer-specific effects, use `baseline $run views --images PATH`
  and `check $run --images OTHER_PATH --note "..."`. Supply registered 8-bit RGBA PNGs with transparent
  margins. Lock projection, focal length, timing and lights in the exporting tool and save those settings.
  Use front.png, 45_deg.png, side.png and back.png at zero elevation. Reserve high_132.png (yaw 132,
  elevation 26) and low_-32.png (yaw -32, elevation -17) with alternate lighting for final. Supply all six
  each time and keep the last two unseen. Only image checks are available for this input.

## Reading the evidence

The silhouette overlay marks lost pixels in coral and additions in cyan. IoU measures intersection over
union. Check mean, 95th percentile and maximum bidirectional contour distances in pixels. A tiny detached
part can leave IoU close to one. Look at component changes, missing pixels and enlarged crops for gaps.
Heat shows the largest channel delta or depth delta multiplied by 80. A silhouette change always counts.
A match requires identical masks, no heat values of 8 or more and no changed part contacts.

For built-in geometry, each view includes depth arrays and the report lists new or lost oriented-box
overlaps. These are clues to clipping or gaps. Intentional joints often overlap, and rotated parts under
nonuniform scales can be approximate. Inspect the named parts. Record any untested poses or effects.
