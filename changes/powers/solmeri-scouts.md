# the Solmeri scouts - found after a fall, and flown home to Solmere
- **Found.** A player born Solmeri (city-born, island-born or the blood that stayed), left for dead in the Overworld or on a far
  world with nobody within 64 blocks to carry them, has one chance in eight of being found by two Solmeri scouts. Rolled before
  captors, cells and every other wakeup, never twice running, and not before the server has fetched Solmere's city. They wake in the
  open where they fell, wounds dressed, everything still on them.
- **The choice.** One scout goes down on a knee and talks (Kingdoms' scene; three sets of lines, one for each kind). No: they leave
  bread and mutton and go. Walking away or not answering for a minute is a no.
- **The flight.** Yes: over one's shoulder, about 45 seconds under black bars, really flown through the worlds: up through the clouds,
  away from the planet, in to Solmere, down over the sea and the roofs to the city's square, with a few lines from the scouts on the
  way. Nothing hurts them. Skip Film (Backspace) or Films set to None puts them down in the city at once; so does logging out on
  the way and coming back.
- **There.** On their feet in the square, Solmere on their star map, the scouts gone after a word. No way back is given.
- For testing: an operator's `/solmere scouts` brings the two to whoever types it, with no fall needed.
- `power.zfighter.solmere.SolmereScouts` (who, when, the flight), `ScoutFlight` (the legs' ways, and the packets), client
  `HomeFlightClient` (the film) and `ScoutPose` (their bodies along the way). `BeamCinematic.running()` answers for this film too, so
  all that waits for one waits for the other.
- Cost: one look at the online players a second; a tick of the flight moves three bodies and keeps the way ahead loaded while it is
  flown (about 500 of the city's blocks). On the client, one pass over the loaded entities a tick for the pose.
- Built; not played.
