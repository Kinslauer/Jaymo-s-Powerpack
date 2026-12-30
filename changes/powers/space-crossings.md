# what you fly at in space stays ahead of you
- **Fly up at something in home's sky and it's still ahead of you in deep space**: the sun, the Pale Moon, Rustfall, Glacia, or a world falling on home. Near the top of the high sky they slide to where deep space has them, and if home would be in the way you come out a little further round it.
- **A world falling on home (the Wroth's too) hangs in deep space where your sky shows it.** It used to hang on the side away from the sun, wherever that was. Its night side is lit by its fires now, so it's never lost in the dark.
- **Your view turns with you at every crossing**, out of home, off the far worlds and falling ones, and back in. You keep moving the way you were going. Flying up at a falling world or Perfection from a far world brings you out facing it.
- **Coming in isn't sudden**: over the last 26 blocks the world's air thickens over your view in its own colour, and clears once you're through. You come out 180 blocks over the ground on the moon and the far worlds, not 96. A Solmeri sees the heat glow too (it still doesn't hurt them).
- **Flying to a falling world and back has no loading screen**, and shows its name.
- A world's night side lightens as it fills your view, so you don't fly at blackness.
- Cost: a few directions worked out each frame near the top of the high sky and in deep space, and one more full-screen fill close on a world or just after a crossing. No new textures or entities, and nothing kept that grows.
- Classes: new `SpaceView`; `SpaceFlight` (`Seamless` carries the turned view), `Incursion`, `Blows`, client `HighSkyClient`, `FallingWorldClient`, `SpaceFlightClient`.
- Not tested: nobody has flown it in the game yet. How the slide, the haze and the turn look, mounts, and Shoulder Surfing's camera at a crossing all need a look.
