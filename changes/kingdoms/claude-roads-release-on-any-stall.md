# Country Roads lets its held chunk workers go whenever the server is held up
- **Server freezes (Deck, 2026-12-06, 5:19 PM and 5:52 PM)**: Country Roads holds each new chunk's structure starts on
  a chunk worker until the roads near it are planned, and lets them go only when it hears that the server thread has
  waited two seconds on a chunk in a world with roads. Twice the server thread waited otherwise, once on a chunk in Deep
  Space (a player standing there) and once on a joining player's spawn entities, while all four chunk workers sat on
  overworld chunks. Nothing could make the chunk the server waited for, and the watchdog stopped the server after 60 s.
  Now a held worker also goes once the server's next tick is two seconds late, whatever it is waiting on
  (`CountryRoadsStall`, `RoadGateStallMixin`), the same lateness the server's own watchdog measures. A chunk let go this
  way is made without its wayside camp, as Country Roads already does when it lets one go.
- Only with Country Roads in the pack. Built; not reproduced in game.
