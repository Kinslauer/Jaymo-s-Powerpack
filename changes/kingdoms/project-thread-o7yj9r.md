# talk wheels: no second wheel under a talk, no raw answer ids on slice buttons
- **One wheel in a talk**: the hail wheel (left of the lock-on dot) no longer draws under a screen (chat aside). Under a
  villager's talk box it stood beside the talk's own wheel as a second, dead wheel (Andy's clip 2026-12-11, Emrah the
  fisherman). It takes no clicks under a screen anyway (`HailsClient#draw`).
- **Slice buttons read as words**: a first-ring slice standing for one MCA answer (the Reply slice's "Is that so?") showed
  the answer's id cut short ("moskingdoms_reply.general") on its button. The button now takes the label the tree's ring
  uses, from the answer's question (`McaDialogueBoxMixin`); `TalkFirst.button` only says whether a slice has one, and
  `TalkFirst.label` falls back to `dialogue.main.<answer>` for an MCA answer instead of cutting its id.
- Lang sweep: `tools/check_lang_keys.py` clean; every hail act, topic, tree and talk word key and every reply topic's
  `dialogue.main.jaymoskingdoms_reply.*` line checked present.
- Built; not played.
