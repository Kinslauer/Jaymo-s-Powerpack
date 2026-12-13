# smoother frames with MCA - pose check no longer throws every frame
- With MCA installed, every humanoid model drawn (players, zombies, villagers, armour) had `PosedCopy.of` search its
  class for MCA's `receivesDeferredAnimationPose` flag again each frame, because `computeIfAbsent` never stores a
  null. Each search threw a `NoSuchFieldException` per superclass. A spark profile from Andy's world showed it among
  the top exception sources on the render thread. Misses are now kept, so each model class is searched once.
- Built by PR checks; not played.
