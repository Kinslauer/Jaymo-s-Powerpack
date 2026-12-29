# past days - older days are thinned when it's all full
- **When all the days together pass 5 GB, the older half is thinned to every fifth day** instead of nothing more being kept; the last ten are always whole. A day that's gone leads to the last
  one before it that's still there, on the ring, by a Chrono's leap and for the Farwatch's cases, and its candle has burnt down.
- **How:** `PastDays.thins`, `PastStore.thin` (each file of copies written anew beside the old and put in its place, one at a time on the store's own thread).
- Built and game-tested; not played.
