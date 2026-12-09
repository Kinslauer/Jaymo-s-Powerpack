# nanite body, part 3b - Tock's voice in you

## What

- **Warnings** (T1). Tock warns of blasts, arrows, lava, a drop into nothing, someone behind you and being badly hurt. It uses the same look and pacing as the Rig Mind's warnings. The lines show on the action bar with a soft amethyst chime that only you hear.
- **Energy** (T2). Tock speaks up when your energy runs low and when it runs out. The mineral-eating line comes with mineral eating, in part 6.
- **Suggestions** (T3). Tock suggests a power when the way ahead suits one: a gap (bridge), a long drop (glider), bars (slip through), a run downhill (ball) or a sheer wall (climb). It only suggests powers you have and the world allows. Each suggestion waits five minutes before it can come again.
- **Teaching** (T5). The first time each of those powers is useful, a tip card shows how it works, headed "New trick. Try this."
- **Catching you** (T4). Tock remarks when the cushion soaks up a fall worth three hearts or more.
- **Chat** (T6). Tock catches these lines before anyone else hears them: "scan", "suit up", "bridge me over" and "report". A line starting with "tock" is also caught, and anything Tock doesn't know gets its list of commands. A line meant for someone else is said aloud as usual.
- **Getting better** (T7). Tock gains levels as its warnings prove right: 10, 30 and 60 of them. Each level lets it see a quarter further, and it remarks on each new one.
- **A Rig Mind too** (R4). Tock says hello to the Mind once and then takes the lead. After that the Mind only warns about its own reactor charge.

## Where

`power/nanite/tock/TockMind`, `power/nanite/tock/TockTalk`, `NanoPayloads.TockOrder`, `RigMind.dangers`/`awake`, and the lang part `nanite_tock.json`.

## Notes

- Tock has no recorded voice. Its lines are text with a chime, because voice clips need the voice tool on Andy's PC.
- After "scan", the pulse itself lights up what it found.

Built. Not played.
