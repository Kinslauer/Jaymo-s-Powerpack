# A hooked fish saved mid-fight swims again after a crash
- A shark held on the line, or a fish grown to its weight while hooked, no longer stays that way if the game was saved during the fight and then crashed. Before, the shark's AI stayed off for good (frozen in the water) and the grown fish kept its bigger size.
- `FishingReal` tags a hooked fish while the fight lasts (`jaymospowers.fish_held`, `jaymospowers.fish_grown`); one that loads with a tag and no fight gets its AI back and its normal size.
- Built by CI; not played.
