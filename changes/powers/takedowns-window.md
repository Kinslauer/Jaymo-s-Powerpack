# Powers: Takedowns window

Stealth kills and non-lethal takedowns get their own window, so they no longer need a key of their own.

- When someone you can take down is in reach, the ] wheel's Utility ring shows a Takedowns slice, and the hint line under the crosshair shows "Takedowns (Lethal / Non-lethal)" in red and blue with the ] key.
- Picking it opens a small window under the crosshair. Turn your view left for Lethal (red) or right for Non-lethal (blue). After a pick from the wheel, a quick tap of ] repeats the same side.
- The window also has its own key, "Takedowns window", which starts unbound.
- Lethal: the stealth kill with what's in your hand (Tools of the Trade weapons use their own move, bare hands use Silent Snap), or the execution on someone downed.
- Non-lethal: Quiet Word's choke hold if you have the perk. Otherwise a new choke-out that everyone has: from behind (or over a sleeper) you choke them until they go out cold, with the sleep Zs, like a non-lethal blunt hit. On someone downed it leaves them out cold instead of dead. Choke-outs work on mobs, not on other players and not on bosses.
- Chrono and Web takedowns show in the Non-lethal half when your power has one, up to 24 blocks away, and they stay on their own keys too.
- Shift + held attack still works as before.

Classes: Finishers (KO_CHOKE and KO_SMOTHER kinds, the Takedown payload, lethalTakedown, quietTakedown, knockoutable), Knockout.chokedOut, Takedowns.powerTakedown, TakedownsClient (new), ActionWheelScreen (TAKEDOWNS slot), ContextHints (the red and blue line), FinisherPose and VictimPose (the choke-out poses).

Built in CI; not played.
