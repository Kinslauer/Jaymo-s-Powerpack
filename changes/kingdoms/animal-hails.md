# Hailing animals: speak softly, shoo, hold out food, pet your own, Sit and Come
- Andy (2026-12-04, on the Jade-on-hails page): "you can speak to them too, and pet your pets from there." The hail wheel
  (middle mouse out of combat mode) now comes up on animals too: any land, sky or water creature that isn't a monster or
  a person (`AnimalHails`). Your words show in your bubble as with people; the animal turns to you, makes its own sound,
  and a small bubble says what it does ("*flicks an ear*"), never words.
- **Speak softly**: it settles, and its herd near with it: one running stops, and none of them spooks at your sprinting,
  digging or scent for a minute (`Herds#settle`). One that knows you for a hunter bolts instead.
- **Shoo** (never your own): it trots off from you for a few seconds (`Herds#shoo`).
- **Hold out food** (while you hold what it eats): it walks to you from anywhere in hail range and eats from your hand,
  just as a right click with that food would feed it (Kitchen's familiarity, a horse's trust, breeding).
- **Pet** (any animal, Andy's answer): your hand reaches out, hearts, its sound, and it settles. Your own pets and horses
  come to you first when out of arm's reach (one told to sit stays put); any other animal only within arm's reach. A wild
  grown one (nobody's, unnamed, unleashed) that bites or scratches when held (Powers' `bites_when_held` and
  `scratches_when_held` tags, and snakes, whose bite poisons) does so, and others may bolt: half the time for herd and
  prey animals, 30% for the rest, less after a soft word or among people (`AnimalHails#boltOdds`, guesses). A tamed horse
  gains a little trust, once a day (`Bonding#petted`, 1.5, less than a brushing).
- **Your pet**: Sit (Stand up when it's sitting) and Come. A horse gets Come only, and comes only if it trusts you enough
  to come to your whistle.
- On an animal, right click stays what it always was (ride, feed, milk, sit) while the wheel is up; Back is a spoke in
  an open topic. The wheel's middle shows "Yours" or "Someone's", then Calm, Wary of you or Frightened.
- Built to Andy's answers on the 11-question page; not played.
