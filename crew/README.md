# The night crew

AI players for the whole pack. Each one has a real game window joined to a real server of its own, presses real keys and mouse
buttons, films what happens and writes down what it saw. Nothing in here ships in the mods, and nothing touches the live server:
`play.sh` refuses to start while anything else runs on port 25565.

| File | What it is |
| --- | --- |
| `setup.sh` | Fetches Java 25, Minecraft, the pack as friends install it and a server into `~/night` (`CREW_HOME`), and builds the driver. Safe to run again. |
| `play.sh start` / `stop` | The server (the Deck's own memory and flags) and the game window. |
| `newcomer.py` | A newcomer's first minutes: signing in, the story, the first step into the world. Timed. |
| `scene.py` | What scenes are made of, and what plays them: `python3 crew/scene.py` lists them, `python3 crew/scene.py --enter <names>` joins and plays them. |
| `scenes/*.py` | The scenes, one file for each subject. |
| `pretend.py` | Plays scenes dry, in seconds, without Minecraft: `python3 crew/pretend.py <scene or file>...`, and again with `--dead` (nothing ever happens). |
| `known.py`, `vanilla.txt` | What `pretend.py` checks names against: our keys, ids, commands and fields read from the source, and Minecraft's own names. |
| `page.py` | The film page: `python3 crew/page.py <out> <films folder>...`, each with `report.json` and `verdicts.json`. |
| `play-now.txt` | Which scenes the next push plays on GitHub. Empty: all of them. |
| `crew.py` | One step by hand: `crew.py "state ;; shot here ;; press Begin Journey"`. |
| `driver/` | The small client mod that presses the keys, reads the screen and takes the pictures (on 127.0.0.1 only). |

Films and `report.json` land in `~/night/films`, pictures in `~/night/shots`.

## Where it runs

- **On GitHub's machines** (`.github/workflows/night-crew.yml`): up to 14 at a time, free while the repository is public. No graphics
  card, so films show what things look like, not how smoothly they run.
- **On the Deck or a PC**, with the live server stopped: `bash crew/setup.sh && bash crew/play.sh start && python3 crew/scene.py --enter`.
  Uses the real screen and graphics card. Not tried there yet.

`OUR_JARS="a.jar" bash crew/setup.sh` swaps in a jar built from a branch, to play a change before it merges.
`PACK_BRANCH=tester-pack` plays what friends have now.

## Slow motion

Without a graphics card a machine draws a few pictures a second. So while a scene plays, the game's clock runs at a quarter speed
(`CREW_PACE`, ticks a second) and the film is put back to true speed afterwards. Times in a scene are game time. Whatever follows
the computer's own clock instead of the game's looks too quick in a film.

## One world for every machine

The `world` job makes land and plays one newcomer through the opening, once. The others start from a copy, kept until
`newcomer.py` changes. The `first-start` batch does not use it: it times a true first start on a new world.

## Writing a scene

One scene plays one thing a player would do. `check()` only what a computer can tell (something is there, a number moved, a screen
opened), and `film()` the rest: how it looks is judged from the film. Name the pull requests it plays in `prs`. A scene must fail
when the thing is broken; if it can't tell, say so in `note()`.

Play it dry before the real game gets it: `python3 crew/pretend.py my-scene`, then `python3 crew/pretend.py --dead my-scene`. The first
finds what would sink it (Python errors, keys, ids, commands, classes and endpoints that don't exist, clips over half a minute, keys
left held, no `check()`), the second whether it can tell that the thing is broken. Neither says anything about the pack itself.
A scene played in survival takes `@in_survival` under `@scene`, which puts creative back however the scene ends.
