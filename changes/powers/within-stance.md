# stance abilities on guard + attack
- **F + attack is now your stance ability**, one per character, picked in the Within (until the Within's editor is in, an op sets it with `/powerdebug stance <ability>`; `default` puts it back). Every one answers a blow from the front in a short window, costs feathers, lets the guard down while it runs and has its own wait:
  - **Side slip** (4 feathers, 5 ticks): slip sideways, and blows and shots miss; hold back to duck (2, 8 ticks: a high blow misses) or forward to hop (2, 8 ticks: a low sweep misses). A miss leaves the thrower open; a right duck or hop readies a riposte.
  - **Take it** (3, 12 ticks): blows from the front land at half (three quarters for a red one), no flinch, no knockback, no stagger; your posture pays, and a blow that would break it lands whole and ends the brace.
  - **Turn aside** (2, 6 ticks): a parry that throws the attacker across your front, turns them away and leaves them open. Not red blows. The default.
  - **Shoulder through** (3, 8 ticks): step in; the first foe in front winding up or swinging has it broken, a heavy posture hit and a push back. A blow that lands is jammed to about a third. Into nothing, you're open a moment.
  - **Wait and answer** (2, 14 ticks, barely moving): a blow from the front misses and you answer at once, harder than a plain blow, with a stagger and 2 feathers back. Not red blows. An empty wait leaves you open a moment.
- **The shove kept its own Shove key** (backslash by default), and the beat of an armed foe's blade further out went with it.
- `StanceAbility` (new; the attachment, the API the Within calls, the `MET` event), `Bash`, `Shove`, `Beat`, `Stances`, `Tempo`, `BashClient`, `BashPose`.
- Built by the PR checks; not played. NPCs don't use stance abilities yet.
