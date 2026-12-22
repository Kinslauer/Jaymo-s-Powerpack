# court held in the throne room: buildings read room by room, and the Room Marker
- **Buildings are read room by room now**, not as one big floor (Andy: the king held court in his castle's kitchen,
  "you dont quite know which room is which"). Walls and doors split each floor into rooms, and each room is named by
  what's in it: a throne, or a chair at the end of a carpet runner, makes the throne room; beds a bedroom (the grandest
  bed the royal bedchamber, rows of plain beds the barracks); furnaces, smokers and ovens the kitchen; an altar, or a
  lectern with pews, the chapel; bookshelves the library; chests and barrels the storeroom; anvils and the like a
  workshop; and the biggest room off the entrance with none of these the great hall. With no throne seat found, the most
  carpeted room left (a runner and a dais) is the throne room: in the clip's keep, the purple-carpeted room Andy named.
  `Rooms`.
- **Court is held in the throne room**, else the great hall, never in a kitchen, bedroom, workshop, storeroom or
  corridor. A throne room with its own throne keeps it: the ruler sits on it, and no stair throne or banner of ours goes
  in. Rulers now sit on the throne while they hold court, and get up to judge, walk their round or go off duty.
  `Seats.court`, `Seats.keep`, `Rulers`.
- **Realms already seated in the wrong room move**, once, the next time their seat is loaded: our stair throne and
  banner come out, and the throne, hall, gate, posts and a panic room go to the right room. A panic room dug before stays
  where it was, empty. `Reseats`.
- **Room Marker** (creative only, in the Operator Utilities tab): use it on a room's floor and pick what the room is from
  a wheel. The mark is kept for that building's plan in `config/jaymoskingdoms/room_marks.json`, so every building made
  from it reads that room the same, and a realm seated there moves its court at once. The pack can ship marks of its own
  in `data/<namespace>/room_marks/`. A marked room always wins over what the reader would call it. `RoomMarks`.
- Built; not played. The room reader has not run in the game: its rules were only tried on the castle from Andy's clip,
  read from his map cache.
