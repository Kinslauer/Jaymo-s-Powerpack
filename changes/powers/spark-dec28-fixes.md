# the ground no longer stutters for the planet map
- **Home's real map** (the ball you see from deep space) was sent to the graphics card again every few seconds, whenever a
  newly loaded chunk changed a spot on it, even with nobody in space. Andy's spark profile of 2026-12-28 had the game's
  thread wait 1.8 s of 95 on it. Explored land is still painted in as it comes, but it's sent only when the ball is about
  to be drawn (`client/power/zfighter/sky/HomeMapClient#sheet`, used by `HighSkyClient` and `WorldsBurst`). It looks the same.
- Checked by the PR build only; not played.
