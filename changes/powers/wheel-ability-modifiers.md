# ] wheel: picked abilities keep their holds and Sneak
- **] as the ability's key**: once a move on the ] wheel's Powers ring (Tab) or the Class ability is your last pick, ] works as that ability's own key. Tap ] for its tap, hold ] for its hold or charge, Sneak + ] for its Sneak version and Sneak + held ] for its Sneak hold. The Use readied move key still works as before.
- **Wheel back**: with an ability picked, holding ] no longer opens the wheel (it holds the ability). Sneak + double ] brings the wheel back: keep the second press held and let go on a slot, or click, as before. Pick anything that isn't an ability (Sit, an emote, a menu) and ] is a tap of it and a hold for the wheel again.
- A Sneak + ] tap goes about a quarter second late, so it can tell a single tap from the double; if you let go of Sneak in that time, Sneak is held for you for the few ticks the tap takes (not with toggled Sneak). Sneak + ] held past that quarter second is the Sneak hold.
- The wheel's move descriptions, the Powers ring hint and the message on picking a move say how ] works now.
- `MeditateClient` (the ] key), `ActionWheelScreen#armed` and `#drive`, `ReadyMove#drive`; lang `action_wheel.json`, `core.json`.
- Not built locally (the PR checks build it); not played.
