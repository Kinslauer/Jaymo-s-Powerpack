# A hooked fish saved mid-fight swims again after a crash
- Vanilla+ fishing: a shark held on the line, or a fish grown to its weight while hooked, no longer stays that way if the game was saved during the fight and then crashed. Before, the shark's AI stayed off for good and the grown fish kept its bigger size.
- `pw/fishing/FishingReal` tags a hooked fish while the fight lasts (`jaymoskitchen.fish_held`, `jaymoskitchen.fish_grown`); one that loads with a tag and no fight gets its AI back and its normal size (same fix as Powers).
- Built by CI; not played.
