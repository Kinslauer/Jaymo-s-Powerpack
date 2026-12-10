# Frig's talk bugs - thank after a faint, real bowl offers, quest answer, Esc leaves
- **Thank after a faint**: a villager who shakes you awake from a faint (`FaintWakers`) now counts as a favour
  (`Recollections` WOKE_YOU, or FED_YOU when they handed you food or drink). Thank shows on the talk wheel; after FED_YOU
  it reads "Thank them for it". New thank lines by tone, and remarks they make later.
- **Bowl offers are real** (`Offers`, `Replies` FOOD): "You'd be welcome to a bowl" now comes with Accept and Decline (a
  hail you answer). Accepted, a villager at a meal at home takes you to their table and you're served with them
  (`Meals.seat`); otherwise they hand you food from what they carry, a stew or soup first. One with no food says so
  instead of offering. Declined, they leave you be.
- **Kind folk feed the hungry**: a gentle or kindhearted villager, or one who likes you, who sees your hunger at 6 or
  under and has food on them, offers some once a day (not to a foe, not while you're downed or fainted, not over an
  open question).
- **Quest acceptance answered** (`Tales.takenOn`): the giver says the picked reply's own `they_say` line, else one by
  temperament; the talk goes back to the wheel. The talk camera no longer waits 12 s for an answer that won't come.
- **Esc or Leave ends a talk at once** (`TalkEscapeMixin`, `DialogueCinematic.escape`): the camera is given back, no
  pause menu over it. Closing an unanswered talk box ends the talk too.
- MCA's talk wheel now carries the answers to a question asked during the talk (`TalkFirst` answer spokes).
- Built; not played.
