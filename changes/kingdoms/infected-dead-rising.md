# Infected players' bodies rise the next night; infected bodies show it
- Andy: "dead players and npcs should still reanimate after dying, but only if they were infected already." Answers on the question page: all suggestions.
- A player who dies with the Hollow's blight in them (any stage), or who was a zombie Hollow already, leaves a body that gets up the next night as the zombie wearing their face, as a blighted villager's body does (`BlightSpread.infected`, `died`, `rise`). Only their own body is marked (looked for up to a minute, by owner). A headless one never gets up.
- Infected bodies (players' and villagers') are marked for Kitchen's slow rot, and until they rise they give off the blight's faint grey motes, twitching now and then with a low groan (`BlightSpread.stir`, `KitchenCompat.twitch`), so you can tell which to burn.
- A blighted body kept by a rite or a salt-and-herb wrap doesn't get up while it's kept.
- Built; not played.
