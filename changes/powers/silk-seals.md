# Web Slinger: web things shut

- Tap a Web Shot at a door, gate, trapdoor, chest, barrel or shulker box and it's webbed as it stands: nobody opens or closes it, villagers and redstone included.
- A webbed lever or button stays the way it was. One webbed while it's pressed in stays pressed until the web goes.
- Tap a shot at a dropped item and it's carried off and hangs on the wall behind. Walk up to it and you can still pick it up.
- A blade, shears or anything burning takes the web off at once. Bare hands take three punches. Left alone it frays after five minutes. The door under it can't be mined until the web is off.
- Webs loaded with another kind of cartridge, and charged shots, do what they did.
- `WebSeals`, `WebSealsRenderer`, `WebSealedDoorMixin`. Each web costs one look at its block a tick, 96 at most in a world. Game tests cover a door, a lever and an item.
- Built; not played.
