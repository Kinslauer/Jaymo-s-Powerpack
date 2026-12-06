# Quiet look switching without garbled textures

Changing `/texturelook vanilla|reason` or `/lowend on|off` now shows only the look change instead of piling up chat feedback, toasts, tip cards, biome titles and the Mojang white-bordered reload bar, and no longer leaves garbled textures on screen during or after the reload.

- `client/LookSwitch`: serializes `/texturelook` and `/lowend` switches so preset/shader changes never race against a resource pack reload, clears and suppresses toasts, tip cards, biome titles (`client/bits/BiomeTitle`) and title cards (`client/hud/TitleCard`) through the switch and a brief settle window, and refreshes chunk geometry (`levelExtractor.allChanged()`) once the reload finishes.
- `client/mixin/LookSwitchOverlayMixin` and `client/mixin/LookSwitchToastMixin`: replace vanilla's red Mojang screen and white-bordered progress bar with a plain dark veil during look-switch reloads (hiding mid-reload atlas swaps until fade-out) and suppress vanilla/now-playing toasts while switching.
- `client/TextureLook` and `client/PackResourcePacks`: batch missing look-pack downloads in parallel and apply them together in one single resource reload instead of firing one reload per downloaded pack over a minute, with a generation check so switching back to vanilla cancels any in-flight download batch.
- `client/LowEndMode`: defers `/lowend on|off` onto the client thread serialized through `LookSwitch`, updates max mip levels and rebuilds textures when applying a graphics preset changes mipmap/anisotropy/filtering before toggling Iris shaders and Distant Horizons, and drops command feedback on switch (bare `/texturelook` and `/lowend` still report current state).

Built with `./gradlew.bat build --no-daemon`; not played in-game.
