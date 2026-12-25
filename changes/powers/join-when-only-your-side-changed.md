# You can join when an update only changed your own side
- **Joining**: the server used to turn away any Powers version but its own. It now compares a shared version, which moves
  only when an update changed something the server and your game both use. After an update of screens, art, sounds or words
  you can join without updating the server first, and friends can still join with the older one.
- When it does turn you away, the numbers on that screen are the shared versions, so they can be lower than the mod's own.
- `shared_version` in gradle.properties, moved by `tools/release.py`. This update itself still needs the server updated once.
- **Updates**: Prism now waits for the Deck. A new version reaches your game when the server gets it, not when it's merged,
  so your game is never ahead of the server.
