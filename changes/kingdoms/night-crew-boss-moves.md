# the Fallen Icon and the Nehemoth get their lost moves back
- **The Fallen Icon** puts his greatsword away in his first form and his mace away once he rises. Both hiding steps, his rise, his
  death and the way he first appears had been thrown out as unreadable, so he kept both weapons.
- **The Nehemoth's** left swipe and his quick right swipe are seen again: he struck without moving.
- Cause: where a part doesn't move, the two animation files said "linear" or "easeInOutSine" instead of 0, and GeckoLib drops the
  whole move for it. Each now says 0, as the same parts do in their sister moves.
