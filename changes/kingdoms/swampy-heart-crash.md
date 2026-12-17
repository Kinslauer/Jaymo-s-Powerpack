# game no longer crashes on start-up from the muddy hearts
- **Crash fix**: the client crashed while loading ("Mixin transformation of net.minecraft.client.gui.Hud failed") because the muddy-heart hook named the old `RenderPipeline` package (`com.mojang.blaze3d.pipeline`); 26.3 has it at `com.mojang.renderpearl.api.pipeline`. The hook now points at the real call, so the game starts and hearts turn swampy under the gritshell's mud as meant.
- `HudSwampyHeartMixin` target checked against the 26.3 `Hud.extractHeart` bytecode; the other 22 mixins with vanilla targets changed by the 2026-12-16/17 PRs checked the same way and pass.
- Built; not played.
