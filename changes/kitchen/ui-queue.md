# UI overhaul step 2: one message line for Vanilla+
- Kitchen's own copy of the one message line (`client/hud/MessageLine`, generated from `tools/ui_style/MessageLine.java.txt`) runs when Jaymo's Powers isn't installed (Vanilla+). Every action-bar line shows as one line low in the middle in the kit. The same source updates in place, warnings take over at once, nothing stacks, and old lines drop. Tip-type lines are dropped for 5 s after a blow. With Powers installed, Powers' copy does all of this and Kitchen's stays off.
- The carry card uses the kit's frame and fade.
- Built; not played.
