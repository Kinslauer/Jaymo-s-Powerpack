# Boss intro films frame creatures drawn bigger than their hit box
- Halcyon is a 100 block whale on a 6 block hit box, so the intro's creature shot was set back from the box and sat
  inside her. `BossIntroClient.DRAWN` gives such a creature its drawn size and middle, every shot is placed from that,
  and a creature over 12 blocks is never filmed from nearer than 0.8 of its size, nor pulled inside itself by an island
  between the camera and it.
- Built; not played.
