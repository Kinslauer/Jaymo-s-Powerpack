# Falling stars and Nadir Reality skip land that isn't loaded
- Falling stars no longer read the ground height at a spot whose chunk isn't loaded (it loaded the chunk on the server
  thread, a Deck watchdog risk); that drop is skipped.
- When a Nadir Reality wave ends with no one near, the land in chunks that aren't loaded is put back once they load
  again (or when the server stops) instead of loading every chunk the wave touched at once.
- Built; not played.
