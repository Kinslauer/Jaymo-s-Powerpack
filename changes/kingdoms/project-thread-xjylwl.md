# Server crash when an NPC spoke near a player without a nickname
- Fixed a server crash ("duplicate element" in Speech.towardYou): checking whether spoken words name a player built a
  Set.of from the player's name, display name and shown name, and Set.of throws when two of them are the same, which
  is true for most players. The names now go into a plain set. Built; not played.
