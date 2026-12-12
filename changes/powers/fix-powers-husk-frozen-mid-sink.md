# A husk saved while digging under is buried when it loads, not frozen
- A husk that was saved during its one-second dig into the sand (a chunk unloading, an autosave before a crash, leaving the world) no longer comes back standing still for good. Before, it had its AI switched off but no buried tag yet, so nothing ever woke it, and hitting it did nothing to it either.
- `HuskBurrow` tags a sinking husk (`jaymospowers.sinking`, kept in its save); one that loads with the tag finishes going under and waits buried as usual.
- Built by CI; not played.
