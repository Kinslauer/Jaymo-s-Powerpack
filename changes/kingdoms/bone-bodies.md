# Skeletons with bodies of their own: Cavegrown, Ragbones, Bronze Guard, Stagbone
- Andy (12-25): "Can we give skeletons the same treatment?" (as the zombies' Gravebound, Starveling and Fallen Soldier); all four of the New skeleton picks page. Each is still the game's skeleton underneath, with its own name and a spawn egg.
- **Where**: at home 1 skeleton in 3 has that place's body, anywhere else 1 in 12 has one or another, twice as many under a blood moon. Cavegrown: below y 0 with no sky. Bronze Guard: deserts, badlands, near a spawner and in old ruins (`bronze_guard_homes` structure tag). Stagbone: forests and taiga.
- **Cavegrown**: its crust takes three blows or shots, a layer of stone breaking off at each; a pickaxe breaks it all at once and lands. Fire and blasts go through.
- **Ragbones**: every zombie that rotted down to bone and got up (`jaymoskitchen.risen_bones`), and nothing else. 35% faster while its hands are empty.
- **Bronze Guard**: a sword instead of a bow; its shield stops every arrow from the front, while it has its left arm and no other shield.
- **Stagbone**: shoots from 24 blocks (the game's: 15), sees 10 further, and butts anyone who gets close (3 damage and a shove, every 3 s).
- **Strays, bogged and parched** get them too, frosted, mossy or sun-dried. Wither skeletons don't.
- Drawn as the risen dead's are (`BoneBodyLayer`, pieces that follow the bones like armour and give way to real armour); three looks of each. Art and shapes from `kingdoms/tools/gen_bone_bodies.py`.
- Built; not played. Classes: BoneBodies, BoneBodyLayer, BoneBodyShapes, BoneSkinMixin, StagboneShotMixin; `PowersCompat.lostParts`; game tests: BoneBodiesTests.
