# Freerun moves work straight away in a second world
- Vanilla+ freerunning: in single player, after playing one world and opening another in the same game, Long Jump, Leap, Air Roll, Swim Burst and Breach no longer stay locked until the new world's clock passes the old one's. Their last-used times are cleared when the server stops.
- `pw/freerun/moves/RunMoves` clears `LongJump`, `Breach`, `AirRoll`, `SwimBurst` and `Leap` on `SERVER_STOPPING` (same fix as Powers).
- Built by CI; not played.
