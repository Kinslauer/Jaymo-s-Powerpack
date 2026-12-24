# Immersive Machinery: the iron drill is forged, tunnel diggers can bring the roof down

- The tunnel digger's iron drill is forged at the Tool Station like the other iron parts (two metal pick heads and a
  metal plate, with an iron block), not crafted on the grid (`ToolBuilds`).
- Cave-ins learn of machines (`CaveIns.machineMined`, called by Kingdoms): a block a tunnel digger mines can set the
  roof shaking (a small chance per block, only under stone, never within six blocks of a roof already shaking), and it
  comes down as a player's cave-in does.
- Built; not played.
