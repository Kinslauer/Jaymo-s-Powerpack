# Z Fighter quests wave 2 - masters' tales
The three Z Fighter sagas are tales now (`zf_ashes`, `zf_sky`, `zf_crown`), with what they needed from the tale engine:
- **A master's start** (`"by": "master"`): a Z Fighter master within 48 blocks asks a fighter with ki for a private word
  when a tale of his suits them (the Keeper for `"keeper": true`), and asking him about the old story in his menu starts
  it at once. One master's tale at a time.
- **A `zfighter` step**: a beat played by Jaymo's Powers (the palm, the pillars at sunset, the scar, the band, the
  ward...) or a wait on the fighter's own saga; its answer is the roll `zf`. Conditions `zfighter` and `zf:<key>` (a saga
  told, a form, the band carried, how a story foe's fight ended, the Keeper's question's answer).
- **Places** `monolith` (the nearest sleeper's stone), `monolith_town` (the town nearest it), and Powers' `zf:shrine`,
  `zf:tower` and `zf:lookout`.
- **A `defend` step's `from`**: the waves come from that place's side (the three nights by the sleeper come from the
  stone).
- Masters' and the Keeper's talk menus answer an open tale step first.
- Compiled; not played.
