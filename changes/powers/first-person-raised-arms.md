# First person: raised arms no longer show as two flat brown blocks
- With First-person Model drawing your body, arms raised toward the view (the Z Fighter ki barrage's palms held out, a
  two-handed push, a guard) filled the screen with two big flat blocks in the shoulder's plain colour. FirstPersonTrim cuts
  the arms 4 px down and caps the cut so looking down shows a closed sleeve; with the arm raised, that cap turned to face
  the camera. Now an arm is only capped while it hangs (within 60 degrees of straight down); a raised arm is cut open, so
  you see your sleeve and skin along the arm's length.
- `client/FirstPersonTrim` (hanging check, open arm cut cache). Built; not played.
