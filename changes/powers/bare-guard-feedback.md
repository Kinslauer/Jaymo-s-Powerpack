# bare fists guard in combat mode, block feedback
- **Bare-fist guard works**: in combat mode with empty hands, F never told the server it was held, so the fists never came up and every blow "found no guard". Now they come up and stop blows from the front (`GuardKeyClient` counts `BareGuard.can`, as Kitchen's copy does).
- **Block feedback**: a bare-fist block lands with a solid thud, rings the incoming-blow cue (a beaten-down guard shows the cue breaking), and counts as a block for the training partner's words (`BareGuard.meet`: `IncomingBlows.met`, `Learning.guarded`). Raised bare fists count as a raised guard for "through" and "late" (`StopTiming`).
- Built; not played.
