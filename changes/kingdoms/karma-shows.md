# Karma shows - marks on your face, what folk make of you, purity
- **Marks** (Fable-style): your deeds show on your face and hands in three stages. Light warms the skin gold; blood
  greys it with dark rings under the eyes; malice yellows it with a low scowling brow and a crooked mouth; a coarse
  life (heavy drinking, cheating, too many lovers) flushes the cheeks with broken veins. A mixed life wears all of
  them. Everyone sees them, you too in third person and on your own first-person hands. A full mask or the symbiote
  suit hides them (a mask still shows the blood a little in how people treat you).
- **Signs**: crows follow a bloody player by day under open sky, one per stage, circling overhead. Herds and wild
  animals grow calm around a light player (no spooking or scattering, shy deer come close at the top stage). Dogs
  growl at the bloodiest.
- **How folk treat you**: shopkeepers watch a malicious player's hands and say so once a day; children hide behind
  adults from a bloody player and trail one they find funny; frightened folk step out of your way. Guards and hails
  start tenser with the bloody and malicious, easier with the light; the light are greeted warmly.
- **Opinions**: every villager keeps how frightening, attractive and funny they find you. Threats, killing kin,
  striking, cutting someone down or a kill they see scare them (hearsay counts half); jokes they like amuse them; it
  drifts back a little each day. Frightening or attractive enough gets up to 10% off each; attraction helps flirting
  and kissing; a drinker who finds you funny buys you a round once a day.
- **Purity**: a hidden second meter. A second bout of drinking in a day, flirting or kissing someone else while
  married, or keeping several lovers wears it down (and shows as the coarse mark); clean days, and keeping your
  patron's commandments, slowly restore it.
- **Tales**: 175 quest endings across 43 tales now weigh on your karma (light, malice or blood) by what you chose.
- `/kingdom karma purity <n>` for testing; `/kingdom karma` shows the marks and purity.
- Classes: KarmaMarks, Purity, Opinions, client KarmaLook + KarmaHandMixin; Hails, Herds, Crow, Tales, Recollections,
  McaDialogueMixin, VillagerPriceMixin wired in. Built; not played. The face marks sit on the stock eye rows, so on
  some MCA faces they may sit a pixel off.
