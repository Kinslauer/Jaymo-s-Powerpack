# Freerun moves work straight away in a second world
- In single player, after playing one world and opening another in the same game, Long Jump, Leap, Air Roll, Swim Burst and Breach no longer stay locked until the new world's clock passes the old one's. Their last-used times are cleared when the server stops, as the rest of freerunning already was.
- `RunMoves` clears `LongJump`, `Breach`, `AirRoll`, `SwimBurst` and `Leap` on `SERVER_STOPPING`.
- Built by CI; not played.
