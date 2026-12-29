# past days - one can be walked into (operators only, for now)
- **`/past go <day>` and `/past home`** (operators, for testing): the Overworld as it stood at the end of that day, where you're standing or on the nearest
  ground there was. A door home stays open behind you. It only goes to days that have been kept (`past-days-kept`).
- **Its edges:** a chunk nobody had found by then isn't there at all. Fall off the edge, or die, and you wake where you left from, with what you had.
- **Two players** can be in the same day together, or in two different days (`dimension/past`, `past_too`). A third day has to wait until one is empty.
- **How:** `past/PastLand` lays each chunk from the copies of that day where something has changed since, and from today's land where nothing has. `past/PastVisits`
  is the going, the door and the way home. Each visit starts afresh; nothing done there reaches today yet.
- Built and game-tested; not played.
