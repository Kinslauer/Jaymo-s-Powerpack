# heavy blows that had lost their warning show the red star again
- **Three heavy blows came with a sound and nothing to see** since the old fight was taken out: the sand worm's bite, the grab of the thing under a wreck, and the snow giant's leap. Each now shows the red star over its drum from the moment it winds up (`PowersCompat.tellGreat`).
- **Where the star stands:** these three are so big, or so far under you, that a star at their own eyes would be hidden in their bodies. It stands up to two blocks in front of your eyes instead, on the side the blow comes from. When the creature is straight under or over you (the thing under the wreck), it stands ahead of you.
- **The rest keep what they show:** captains, champions, bosses' shoves, guns, the frost giant, the grave brute, the bloated dead and form blows already had their own star or sound. Only the call to the old crosshair cue, which did nothing, is gone from them (`PowersCompat.tellIncoming` removed), and with it a warning in the log.
- The wreck thing's lash is a light blow and is still only heard.
- Game tests: `GreatTellTests` (the star is near the foe's eyes and never inside the creature). Not seen in game.
