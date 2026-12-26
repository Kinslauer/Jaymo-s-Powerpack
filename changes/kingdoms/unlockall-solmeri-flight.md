# /unlockall gives a Solmeri free flight and all their gold

- **/unlockall** skipped two things a Solmeri earns by doing: flight, which starts at 8 seconds a time and only frees up with
  practice, and how far up the arm the gold reaches. It gives both now: flight as long as you like, at full speed, with the
  boom, and gold to the shoulder (the blood that stayed stops at the forearm, as ever). Someone of other blood who won the
  gold gets all of it too, and flies by it (`TestUnlocks`, `GravitasPlayers.unlockAll`, `SolmeriFlight.unlockAll`).
- Any setback is over when you use it. Going down, running from a fight or long away from heavy ground can still cost a
  step of the gold afterwards, as before; a born Solmeri's flight doesn't go by the gold.
- A Solmeri who has never been to Solmere still gets their homecoming there. Gold the scourge burnt out stays gone.
- Already used it? Use it again. **/unlockall undo** puts the flight and the gold back to how they were.
- Game test `unlockAllGivesTheirGoldAndFlight`; not played.
