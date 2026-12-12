# Lead foot switching (Hellish Quart pick)

Every weapon's swings now come in a left-foot and a right-foot version. Swing while stepping forward (walking or
running, on the ground) and that swing is a passing cut: your back foot comes through, and that cut and the swings after
it lead with the other foot. Stop swinging for a few seconds and the swing's own foot leads again. Other players see the
same thing on you.

It's only how the legs are drawn: the lead doesn't change a swing's reach, timing or damage.

Classes: `client/combat/LeadFoot` (new), `client/mixin/CrawlAvatarRendererMixin`, `client/mixin/TendModelFeatureRendererMixin`.

Not tested in game: how the swapped legs look on each weapon's clips, and how fast a step has to be to count as a
passing cut (0.09 blocks a tick, a first guess).
