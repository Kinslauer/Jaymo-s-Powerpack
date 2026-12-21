# Survival difficulty: Easier, Normal and Harder

- A new game rule, Survival difficulty (`jaymoskitchen:survival_difficulty`, in Edit Game Rules under Player): 1 Easier, 2 Normal (the default, as before), 3 Harder.
- For players it scales how fast the hunger bar and the water bar go down and how fast the body goes further into cold or heat: half as fast on Easier, one and a half times as fast on Harder. With Jaymo's Powers it also scales bleeding and the odds that a death is final.

Classes: hardcore.SurvivalPreset (new), mixin.SurvivalExhaustionMixin (new), climate.Thirst (second), climate.BodyHeat (second).

Not tested in game: only built by the PR checks. Both packs (Reason and Vanilla+).
