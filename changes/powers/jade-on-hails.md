# Jade's panel on the people you hail, none on the living in combat mode
- **Jade on hails** (Andy: "jade should show on mobs and players you have hailed, it goes away in combat mode", then his picks): out of combat mode, while your hail (the social lock's dot, middle mouse) holds someone, the panel is theirs, crosshair on them or not, and it goes the moment the hail lets go. Under the crosshair, a person, animal or player shows only once you've hailed them; monsters always show. In combat mode nothing living shows; items on the ground and corpses show under the crosshair in or out of it (`client/compat/JadeOnHails`, was `JadeEntitiesOnly`).
- Everyone you've hailed is remembered on you, the last 512, kept through deaths and synced to you alone (`LockOn.HAILED`).
- Jade's server now answers for the one your lock holds from as far as the lock reaches, so their task line ("Resting at home") shows past arm's reach (`mixin/jade/JadeReachMixin`).
- Built; not played.
