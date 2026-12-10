# Downed hails: lock-on key and the hail wheel's clicks live while down
- For Kingdoms' hail wheel while you're downed (Andy's pick b2): awake and down, the lock-on key stays live when Kingdoms sets `LockOnClient.downedHails`, and a press of attack or use gets through while its wheel is up (`LockOnClient.hailWheelUp`), though neither reads as held (`DownedKeysMixin`). Without Kingdoms nothing changes.
- Built; not played.
