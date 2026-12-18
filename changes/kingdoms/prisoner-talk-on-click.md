# prisoners talk on a click or a greeting
- **Right-click a captive in chains** (camps, dungeons, pirate coves), plain or sneaking: their talk opens at once. They
  say who they are, where they were taken from and which way it lies, then the card (Take me there, Free all, Carry,
  Not now). Nothing is decided until you pick, so they still can't be freed by accident. The old "Wait! Hear me out
  first" begging line and its 2-second dead time are gone (`Captives`).
- **Greet a captive** on the hail wheel while you're free: they greet you back by temperament (warm, wary, or bitter,
  and bitter to one who's mocked them), then ask you to take them home in the same talk box. The greeting wins their
  trust as any kind word does (`PrisonTalk.greetedFree`).
- **The box opens the moment you click**: a talk you start (a click or a greeting) now opens the talk box straight away,
  with their line as its first words, instead of waiting over their head as a hail for a second right-click
  (`TalkNet.Opens`, `Menus.askNow`, client `AskHails`). Questions someone comes over to ask you still arrive as hails.
- **Gagged captives** open on the "Pull the gag out" choice, by click or by greeting.
- **Fellow prisoners in a realm's cells**: held there yourself, a plain right-click on one gets their low talk (they turn
  and talk quietly; sour if you've mocked them) instead of their everyday menu. The Plot topic stays on the hail wheel
  (`CellTalk.clicked`).
- **In chains yourself in a camp**: unchanged. A right-click hushes you and they talk low; Greet answers low too.
- Built; not played.
