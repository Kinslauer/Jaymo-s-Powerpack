# Nanite glider no longer crashes a server with Trinkets

Gliding on nanites without an elytra could crash the server about once a second: the game's elytra-wear step looked for a glider to wear down, and Trinkets' version of that step picked from an empty list. A nanite glide now skips the wear step entirely, since there is nothing to wear.
