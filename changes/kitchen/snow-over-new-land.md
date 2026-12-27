# snow, stray cats and patrols no longer make the server wait for new land
- Every tick the snow looked for powder snow at each player's feet and head. Over land still being made that stopped the whole server until it was: 15% of the server's time on a test flight into new land. It now skips a player whose land isn't there yet (`SnowFrost.chillInPowderSnow`).
- The game tries a stray cat or a pillager patrol a little way off from a player, on land it takes for loaded while it is still being made: another 5% of the same flight. They're now tried only on land that is made (`SpawnOnMadeLandMixin`).
- Reason and Vanilla+. Built; not played.
