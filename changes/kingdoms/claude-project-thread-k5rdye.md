# Saint's own sounds for Stegonaut, Atroxiia, Varasuchus and Ignivorus
- Leon Saint's permission covers his sounds too, so the four dragons on Saint's art now sound like Saint's Dragons:
  steps, wingbeats, grumbles and attack sounds keyed in Saint's animations play as the animation reaches them
  (`SaintsSounds.keyframe`, on every controller), a move with no keyed sound plays Saint's sound for it as it starts
  (`SaintsArt.Species.moveSounds`, from the renderer), and hurt, death and Atroxiia's idle grumbles are Saint's. The
  ender dragon growl, ravager steps and ravager death are gone from them. Varasuchus's animations still name Nulljaw's
  sounds; they're played as Varasuchus's own.
- 108 sound files copied unchanged into `sounds/saints/<species>/`, events `saints.<key>` added to sounds.json with
  Saint's volumes and ranges (`kingdoms/tools/import_saints_art.py` now copies sounds too). Credits updated.
- Built. Not played: no subtitles yet; the move sounds are matched by name.
