# the long and hanging guards wait a second on their line
- **Guard forms**: with F held, a notch of the wheel down from the low line only takes you into the long guard once you've held the low line for a second, and a notch up from the high line only into the hanging guard once you've held the high line for a second. Notches sooner are dropped, so a fast scroll stops on the low or high line, as a fast scroll down stops on the knee before prone. (Andy, 2026-12-15: "there should be a buffer like the prone drop, so players arent always entering long and hanging guard".)
- How: `GuardLineScroll.FORM_AFTER_TICKS` (20 ticks) from the moment the wheel put you on that line; a line you were already on (from before, or set another way) counts as held long enough.
- Built; not played.
