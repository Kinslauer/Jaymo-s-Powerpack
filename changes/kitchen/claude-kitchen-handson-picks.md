# hands-on cooking - Andy's picks from Hands-On Delight
- **Food on stations**: what is in a pot, pan, oven, board or steamer is drawn on the station for everyone, spinning while it's stirred or tossed, flipping when it's turned; the finished dish sits there until it's taken.
- **Recipe book**: sneak while looking at a station to see what you can make there with what you carry (and what's on it), what you're one thing short of, and, for a dish you picked, its ingredients and tool.
- **Drinks on tap**: the brewing keg's and tea kettle's drinks no longer pop out all at once; they wait in the station and are poured one at a time into an empty glass bottle (honey drips from the keg's tap, water from the tipped kettle). A new brew waits until the last is poured; what's left spills on the floor if the station is broken.
- **Frying pan toss**: at a pan, click with an empty hand to toss the food and flip it (the tongs still work).
- **Cutting board**: takes up to 16 of the same item; one cut does them all, and the pieces go into your inventory.
- **Sushi**: after the roll comes a timed knife cut, like the sandwich's; a clean cut keeps the roll's grade.
- **Close-up camera**: while you're working a station you clicked, the camera moves above it, slides along a row of stations as you move between them, and your look shows as a dot on the station; it goes back when you stop or step away.
- Classes: cooking/hands/Table, HandsOn, Runs, PourRuns, GrillRun, SequenceRun; delight/CuttingBoardBlock; net/Payloads (HandsSync shown, tap); client/hands/StationFood, RecipeBook, CookCam, HandsHud, Readouts, HandsClient; client/mixin/CookCamMixin; client/delight/CuttingBoardRenderer; lang part handson_picks.
- Built; not played. Not tested: none of this was compiled or run here; the camera, the food drawn on stations and the recipe book page haven't been seen in game. Drinks left in a keg or kettle are lost on a restart (dropped as items when the server stops).
