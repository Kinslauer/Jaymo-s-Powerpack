# smoother frames with MCA - pose check no longer throws every frame
- Kitchen's copy of `pw/client/PosedCopy` had the same miss: with MCA installed, every humanoid model drawn had its
  class searched for MCA's flag again each frame, throwing a `NoSuchFieldException` per superclass. Misses are now
  kept, so each model class is searched once.
- Built by PR checks; not played.
