# Tie hair reads Untie hair once your hair is tied
- **Untie hair** (Andy: "While your hair is tied, the option should say untie, and vice versa"): once you've tied your hair with the ] wheel's gesture, its slot reads Untie hair (the tie's motion run back and quicker, 2 seconds), and Tie hair again after. A gesture cut short leaves it as it was. Vanilla+ has no hair of its own to change, so this only remembers which way you left it.
- Classes: `pw.core.Emotes` (`UNTIE_HAIR`, `HAIR_UP`, `hairTied`), `pw.client.EmotePose`, `pw.client.ActionWheelScreen`; lang `wheel.json`.
- Built by the PR checks only; not played.
