# Bed view stays over the pillow
- In bed, the first-person view is vanilla's again, just over the pillow. A crawl left on from being downed (coming round still prone, then laid in a village bed) moved the eyes a block and a half along the body's facing, into the wall beside or behind the bed. `ProneCameraMixin` now leaves a sleeper's view alone, and `Crawl` ends that left-over crawl (and lying on the back) as a player not downed lies down in a bed, so they're no longer drawn prone in it either. Broken legs still put the crawl back once they're up.
- Built; not played.
