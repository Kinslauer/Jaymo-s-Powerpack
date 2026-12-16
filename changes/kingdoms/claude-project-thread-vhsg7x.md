# game starts again - weapon catalogue no longer crashes a world on join
- **Crash fixed**: joining a world could crash the server ("Exception in server tick loop", ExceptionInInitializerError in
  `Arsenal$Arm`) when a guard was dressed before anyone else had been armed. The weapon catalogue's item-id table was built
  by `Arsenal` from `Arm.values()` while `Arm`'s own weapons were still being built through `Arsenal`'s helpers; it now
  lives in `Arm` (`Arm.FAMILY_OF`) and fills after the weapons are set, so the classes load in any order.
- Built; loading checked in a bare JVM (old code reproduces the crash, new code loads in every order); not played.
