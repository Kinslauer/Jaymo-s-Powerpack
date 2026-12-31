# hails: middle mouse holds someone till you let them go
- **The dot** (Andy: "i want the dot outside of combat to only appear while holding the mmb, then after locking on a target it stays toggled until you use mmb again or escape or you leave the conversation through talk"): out of combat mode it shows only while middle mouse is down, takes whoever it rests on, and stays on them when you let the button go. Middle mouse again lets them go, and so does Esc (which then doesn't pause; Esc again does). Looking away no longer does (`LockOnClient`, `HailKey`, `HailEscapeMixin`).
- **Changing over**: kept down after letting someone go, middle mouse brings the dot back for someone else. Pressed while you're turned away from the one held, it goes straight to whoever is in front of you.
- **Close up**: the dot takes someone you stand face to face with. It measured to the middle of their body, so with your eyes on their face they counted as out of the way.
- **Who it takes**: a person or an animal in reach of the dot before a golem or an armour stand nearer the middle.
- **It ends by itself** only when there's nobody to talk to: they're dead, down, asleep, or haven't been able to hear you for ten seconds. A monster still locked as combat mode ends is let go.
- **The dot with no choices**: the server drops a lock it can't see for a while, and was never told again, so the dot stayed on someone nobody could talk to. It's told once a second now (`LockOn#set`).
- **Combat mode** locks as it did. If it comes on while someone is hailed and you're looking elsewhere, they're let go, not fought. Tapping middle mouse with a foe about squares up to them only when they're by the crosshair, so it no longer stops the dot coming up.
- **Jade** follows the one hailed while you're turned toward them, and shows blocks again when you turn away.
- Not played. `HailKey` alone was run through its cases outside the game.
