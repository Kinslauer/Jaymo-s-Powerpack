# Overheard words show as dots till you make them out
- **Overheard lines are muffled** (Dege's clip, 2026-12-12: a captives' camp where half a dozen speech bubbles filled
  the screen). Words not said to you show over the speaker's head as "• • •" in the same bubble and colour, so you still
  see who is talking to whom. A speaker's run of muffled lines is one row of dots.
- **Ways to make them out** (`Earshot`, numbers are first guesses): walk within 4 blocks; sneak and stand still for a
  second to hear to 8; sit on a cushion or any seat that isn't a mount to hear to 12. Shouts (lines ending in "!")
  carry to 16. A line once made out stays readable.
- **Beg pardon**: the hail wheel's Reply ring offers "Beg pardon?" on someone whose line you only saw as dots in the last
  30 seconds. They say it again to you, plainly. After a talk, a Reply or a Beg pardon, that person's words are readable
  at any distance for 2 minutes.
- Words to you, MCA villagers' lines (sent to you alone), other players' words and the talk box are never muffled.
- Beg pardon is client side: others near don't see your "Beg pardon?" and the server doesn't know you asked.
- Classes: `Earshot` (new), `SpeechBubbles`, `HailsClient`, `JaymosKingdomsClient`; lang part `earshot.json`.
- Not built locally (this cloud session can't reach maven.fabricmc.net; the PR checks build it). Not played.
