# Solmeri take off with the charge jump
- **The take-off is on the charge meter**: stand still, hold Sneak, hold Jump, and let go in the orange to shoot up into flight with
  the ground breaking up round you. Let go anywhere else and it is the ordinary charged leap.
- Sneak and a double-tapped Jump on the ground no longer takes off. (On open ground it hardly could: the first tap had you in the air
  before the second.) Double-tapping Jump in the air starts and stops flight as before.
- The server no longer asks that Sneak still be down as the launch reaches it, so letting go of both keys at once works.
- Code: `GravitasClient#canTakeOff` and `#takeOff` (called by Powers), `GravitasPlayers#mayTakeOff`, `SolmeriFlight`. Game test:
  `SolmeriTests#theChargeJumpLaunchesOnlyWhoCanFly`.
- Built by CI; not played.
