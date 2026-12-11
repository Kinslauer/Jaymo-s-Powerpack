# Foes waiting their turn swing again after a reload
- **Foes stuck waiting their turn** (`combat/Crowds`): a foe waiting its turn round a player carries a tag that is saved
  with it, but the list of who is waiting lives only while it stays loaded. One that was waiting when its chunk unloaded
  or the server stopped came back still tagged with nothing to take the tag off: it never wound up a blow again, a
  goal-driven one never closed in, and an MCA villager's brain stayed paused (Kingdoms' turns). Any mob loaded in now has
  the tag cleared; it waits again only if a crowd puts it back in line. This also clears the same tag left by Kingdoms'
  Dread on a foe that was still running in fright when it was saved.
- Built; not played.
