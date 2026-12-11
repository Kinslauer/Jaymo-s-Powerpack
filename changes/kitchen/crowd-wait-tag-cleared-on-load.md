# Foes waiting their turn swing again after a reload
- **Foes stuck waiting their turn** (`pw/combat/Crowds`): a foe waiting its turn round a player carries a tag that is
  saved with it, but the list of who is waiting lives only while it stays loaded. One that was waiting when its chunk
  unloaded or the server stopped came back still tagged with nothing to take the tag off, and never wound up a blow or
  closed in again. Any mob loaded in now has the tag cleared; it waits again only if a crowd puts it back in line. Same
  in Reason and in Vanilla+.
- Built; not played.
