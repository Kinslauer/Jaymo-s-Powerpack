# Wound hit sounds play in Kitchen; no parried packet warnings in the client log
- **Wound sounds**: a blow that hits bone, metal, slime or flesh, a limb breaking and a disarm now play their sounds in
  Kitchen (Vanilla+), with subtitles. Kitchen named these sounds but its `sounds.json` never listed them, so the client
  logged "Unable to play unknown or empty soundEvent: jaymoskitchen:wound.hit.bone" and played nothing. They point at the
  same vanilla sounds as Powers' copies.
- **Parried packet**: a parry no longer sends the old cue packet that no client handles, so the client log stops
  showing "Unknown custom packet payload: jaymoskitchen:parried" on every parry. Parry effects are unchanged; the
  `Guard.PARRIED` event still fires.
- Classes: `pw/combat/Guard` (`cue`), `sounds.json`, lang part `wound_sounds.json`.
- Not built locally (CI builds it); not played.
