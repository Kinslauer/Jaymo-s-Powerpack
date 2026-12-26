# Hit feel, stagger and posture
- The blade holds briefly on contact and catches up within two ticks. Sparks mark the point of contact on metal, and wood, cloth, metal and bare hits sound different. Flashes and low-end mode limit sparks. The server keeps sweeping throughout.
- Blocks cost feathers. Blocks and lost clashes wear down posture, which starts to recover after a quiet second. A parry costs neither. Lose your footing and the guard comes down for two seconds. Heavy hits can send a broken fighter limp with Kitchen.
- Head, arm and leg blows interrupt you differently. Heavy strikes have a shorter parry window. Parry violet blows or get out of the way.
- Separate switches in fight.properties for hit_feel, stagger, posture, guard_cost, heavies, unblockable, heavy_ragdolls and attack_buffer. Contact, Stagger and Posture run on the existing Swing, BladeSweep and Guard paths.
- Built and passed all 242 required Powers game tests. Not played. First-person timing, sound balance, accessibility settings and Kitchen recovery still need a play check.
