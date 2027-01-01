---
type: reference
topic: films
updated: 2027-01-01
---
# The Hind's Men: shot times and sound

For laying sound under the cut filmed on the Deck. Go back to [[Film handoff - Hinds Men on the Deck]].

**Measured, not heard.** Nobody has listened to any of this. Loudness, peaks and the times of the pieces were measured. Whether it sounds good, and whether it fits the picture, needs ears and eyes.

> Later on 2027-01-01: done. `cues.csv` and `cut.csv` now hold times read off the picture, for the finished cut `hinds-men-v2.mp4` (87.87 s). `hinds-men-cut-89s.m4a` is the older mix for the rough cut and doesn't fit the finished one. See [[Film handoff - Hinds Men on the Deck]].

## Fastest way

`sound/hinds-men-cut-89s.m4a` is a new mix for the rough cut: 89.45 s, -16 LUFS, peak -1.7 dB. It uses the lengths listed in the handoff note (each take's seconds, halved). Put it under `hinds-men-rough-v1.mp4` and watch. **It was made without seeing the cut**, so expect some hits to land early or late.

- **From the order files:** the blade, Crescent, Undertow, Black Tide, the shadow, the dome, every bell stroke, the shadows taken in. They're placed when the key was sent, plus the move's own delay in the code.
- **Guesses:** the parry in L04 (1.6 s in) and the bodies falling in L05 (1.6 s in). Look at these two first.

## To move a sound

The mix is 38 pieces in `sound/pieces/`, laid by two small tables. Nothing needs to be cut by hand.

1. `cut.csv`: the shots in order and their length in the finished cut, in seconds. Change a length and everything after it moves along.
2. `cues.csv`: one line a piece. `at` is the moment in that shot, in seconds of the finished cut, where the piece's mark should land (the clash, the splash, the bell). `gain_db` is its loudness. Delete a line to leave a piece out. `mark` belongs to the piece: leave it alone.
3. Build it again, from the `sound` folder:
   ```bash
   python3 lay-sound.py new-mix.m4a
   python3 lay-sound.py with-sound.mp4 /home/deck/farwatch-film/game/film/hinds-men-rough-v1.mp4
   ```

It needs python3 and ffmpeg only, and brings the result to -16 LUFS by itself. The second line copies the picture as it is.

The music and the sea are pieces too (`music-…`, `bed-…`). Each stroke of the bell carries its own chord, so strokes can move freely. `music-2-fight` is one run of 13.6 s from L04 to the wave in L07: if those four shots change length a lot, let it start later rather than cutting it.

## The drawn film, shot by shot

Times are minutes and seconds into `hinds-men-sound.m4a` and the drawn video. 21 shots; 3 and 7 are in two parts.

| Drawn shot | Start | End | What it shows | Real shot | Moments inside it |
|---|---|---|---|---|---|
| (card) | 0:00.00 | 0:03.60 | Opening words on black | none | |
| 1 | 0:03.60 | 0:09.80 | The bell at night, the keeper alone | L01 |  |
| 2 | 0:09.80 | 0:16.80 | Nine come up out of the sea | none | first head breaks the water 0:11.35 |
| 3 | 0:16.80 | 0:19.80 | His eyes open | none | eyes open 0:18.25 |
| 3b | 0:19.80 | 0:22.70 | Water runs up his arm into the blade | L03 | the blade is whole 0:20.55 |
| 4 | 0:22.70 | 0:27.90 | Nine at the gate, its lamp goes out | L02 | the lamp goes out 0:24.03 |
| 5 | 0:27.90 | 0:32.40 | The captain is parried, then cut down | L04 | the blades meet 0:29.02; the cut back 0:30.06; he hits the ground 0:30.73 |
| 6 | 0:32.40 | 0:36.70 | The bosun's anchor, then Crescent | L05 | he ducks the anchor 0:33.82; Crescent 0:34.40; they hit the ground 0:35.26 |
| 7a | 0:36.70 | 0:39.20 | Undertow from above: he goes under | L06, first half | he goes under 0:37.76 |
| 7b | 0:39.20 | 0:42.40 | Undertow: he comes up behind the harpooner | L06, second half | he comes up 0:39.20; the cut 0:39.85 |
| 8 | 0:42.40 | 0:47.00 | Black Tide, at the lens | L07 | the wave leaves him 0:43.58; over the lens 0:44.90 |
| 9 | 0:47.00 | 0:54.00 | He walks away, and they get up | none | the harpoon goes through 0:51.57 |
| 10 | 0:54.00 | 0:58.60 | He falls, the hat rolls | none | on his knees 0:54.50; down 0:56.08 |
| 11 | 0:58.60 | 1:05.60 | His shadow stands up | L08 | it starts to rise 1:01.10; its eyes light 1:03.65 |
| 12 | 1:05.60 | 1:10.00 | The dead at the bell turn round | none | they turn 1:07.50 |
| 13 | 1:10.00 | 1:16.60 | Maelstrom closes over the yard | L09 | the dome starts to rise 1:12.35; the dome is whole 1:14.35 |
| 14 | 1:16.60 | 1:24.00 | The shade among them under water | none |  |
| 15 | 1:24.00 | 1:40.60 | Nine strokes | L10a, L10b, L10c | stroke 1 1:25.25; stroke 2 1:27.35; stroke 3 1:29.05; stroke 4 1:30.35; stroke 5 1:31.45; stroke 6 1:32.45; stroke 7 1:33.35; stroke 8 1:34.75; stroke 9 1:37.35 |
| 16 | 1:40.60 | 1:44.80 | The water falls | L11 | the dome comes down 1:41.65 |
| 17 | 1:44.80 | 1:51.40 | First light, nine laid straight | L12 |  |
| 18 | 1:51.40 | 1:56.80 | The sun finds him | none | he starts to burn 1:52.40 |
| 19 | 1:56.80 | 2:02.80 | Nine shadows taken in | L13 | the first shadow comes 1:57.05; the ring, he is flesh again 1:59.70 |
| 20 | 2:02.80 | 2:07.20 | He picks up the hat | none | the hat leaves the ground 2:03.75 |
| 21 | 2:07.20 | 2:16.20 | Morning, one more stroke | L14 | the tenth stroke 2:10.30 |
| (title) | 2:16.20 | 2:21.80 | The name of the film, on black | none | |

The real cut plays the gate (L02) before the blade (L03); the drawn film has them the other way round. The card, the title and the captions aren't in the real cut.

The game's own sounds are missing from the pieces, because Minecraft's files weren't available: they use the pack's effects, with the bell, sea, drums and music made for this film.
