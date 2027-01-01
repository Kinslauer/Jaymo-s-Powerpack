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
| `crew.py` | One step by hand: `crew.py "state ;; shot here ;; press Begin Journey"`. |
| `driver/` | The small client mod that presses the keys, reads the screen and takes the pictures (on 127.0.0.1 only). |

Films and `report.json` land in `~/night/films`, pictures in `~/night/shots`.

## Where it runs

- **On GitHub's machines** (`.github/workflows/night-crew.yml`): eight at a time, free while the repository is public. No graphics
  card, so films show what things look like, not how smoothly they run.
- **On the Deck or a PC**, with the live server stopped: `bash crew/setup.sh && bash crew/play.sh start && python3 crew/scene.py --enter`.
  Uses the real screen and graphics card. Not tried there yet.

`OUR_JARS="a.jar" bash crew/setup.sh` swaps in a jar built from a branch, to play a change before it merges.
`PACK_BRANCH=tester-pack` plays what friends have now.

## Writing a scene

One scene plays one thing a player would do. `check()` only what a computer can tell (something is there, a number moved, a screen
opened), and `film()` the rest: how it looks is judged from the film. Name the pull requests it plays in `prs`. A scene must fail
when the thing is broken; if it can't tell, say so in `note()`.
