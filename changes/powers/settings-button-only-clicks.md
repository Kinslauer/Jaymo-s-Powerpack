# Settings page: a setting changes only when its own button is clicked
- Andy's Low-end mode went on by itself on Dec 11 at 6:45 AM while he was changing the look settings: a click anywhere on a Settings row stepped that row's setting, and Low-end sits right under Menu look. Low-end mode then kept Distant Horizons and the shaders off, which showed as a short render distance.
- Clicks (left for the next choice, right for the one before) now only count on the row's value button at its right end. The row still lights up and shows its tip on hover; the tip now says to click its button (`client/menu/SettingsScreen.mouseClicked`, `menu.jaymospowers.settings.how`).
- Built by CI; not played.
