# Hoarfrost picks 2: grades of snowfall, haze and clouds of snow
- **Seven grades of snow** (`disasters/Snowfall`, after Hoarfrost by Pocky, MIT; our own code and numbers): where it snows, it's now light snow, snow, heavy snow, large flakes, a light blizzard, a blizzard or a whiteout. A snowy spell picks light to large flakes for each few hours and each patch of land ~384 blocks across (deep winter leans heavier); a strong wind or a thunderstorm turns heavy snow into a light blizzard; the land's blizzards are a blizzard at their body and a whiteout at their heart. Grades blend into each other.
- **Flurries under a clear sky**: in the cold north one spell in three brings light flakes with no storm, coming and going gently.
- **Flakes on the wind** (`client/disasters/SnowfallClient`): our own flakes round the camera by grade (few and small, thick, big and slow, driven sideways), riding the world wind's gusts and calmer in the lee; fine grains skate over the ground in a blizzard and now and then a clump tumbles past. Particle Rain still draws the game's snow underneath.
- **Haze**: a cold blue-grey haze closes in with the grade, from far off in snow to ~8 blocks in a whiteout; never indoors (`SkiesFogMixin`).
- **Clouds of snow**: from large flakes up, low clouds of blown snow roll over open ground with the wind.
- **A whiteout hides you**: mobs see a player in the open at 0.6x range in a blizzard, 0.3x in a whiteout (`Senses` via `Snowfall.sight`).
- **Command**: `/kingdom disaster snow <none|light_snow|snow|heavy_snow|large_flakes|light_blizzard|blizzard|whiteout> [seconds]` (default 600 s) sets the grade everywhere cold; `disaster clear` ends it.
- Compiled; not played. Flake counts, sights and odds are first guesses.
