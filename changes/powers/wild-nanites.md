# Wild nanites - out of falling stars, three strains, hunting and taking players, starving out, rivals of the symbiotes
- **Out of the sky**: one falling star in six (from the first day) carries wild nanites, which climb out of the crater as a
  Nanite Swarm of one of three strains: amethyst (7 in 10), crimson (2 in 10) or silver (1 in 10). Its cubes are near-black
  and its glints pulse from black up to the strain's colour; nanite mobs it makes pulse the same way.
- **Amethyst** hunts the nearest player without nanites in them, searching 250 blocks, flying straight over the land when
  far; **crimson** goes for anything living within 24, players first; **silver** stays where it fell and only takes
  whoever finds it. With no one to take, amethyst and crimson sink into a mob, which keeps the strain and passes it on
  mob to mob when it dies.
- **Taken**: the swarm pours into you and you have nanites, with the starter powers. Crimson in you pushes you to rage in
  a fight (strength and speed after each blow given or taken) and burns through a mob it's in; silver slowly mends you.
  Wild nanites can't be expelled.
- **Starving**: a whole day with your nanite energy empty and they leave you as a swarm, and never take you again.
- **Swarm heritage**: anyone who dies with wild nanites in them wakes the Swarm (Kingdoms), not only a Tinkerer.
- **Rivals**: wild nanites and symbiotes (roaming, in hosts, bonded) go for each other within 16 blocks and hurt each other;
  the winner takes in the loser and heals. A silver swarm never goes first.
- Weaknesses are the Nanite Swarm's own: fire burns it up, water and rain break it apart, arrows mostly go through.
- Classes: power/nanite/wild/WildNanites, WildStrain, WildRivals; NaniteSwarm.WildHuntGoal; FallingStars.heartAt;
  WebSymbioteStrains.rivals; NaniteBody.wild; client NaniteSwarmRenderer, NaniteMobLayer (CloudRegistry.WILD).
  Game tests in NaniteMobTests (73 pass).
- Not yet: the symbiote-like suit for wild hosts, footsteps per strain, and taming in the Nanite Chamber (next PR).
- Built and game-tested; not played.
