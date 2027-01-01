# the suits' faults: bare arms, gaps at the waist, a missing head
- **Sleeves lie on the arms** (Ravok, Agent, Negative, Vaelthorn, Golden Knight, Hyperion, Luxumbra, All-Black, and the
  nano suit): a strip of the wearer's arm showed down the outside. A model's right is Minecraft's left, so its arms and
  legs went on inside out, by pivots that don't all sit on the joints. They go on the matching side now, lined up by the
  limb's main box (`SymbioteBbModel.matchPlayerPart`, `limbAnchorX`). The nano blade stays on the right arm, and
  Faesaral's narrow sleeve is as wide as the arm.
- **No lines of skin between the pieces**: Ravok's, Negative's and Golden Knight's bodies hung a pixel high and left a
  line at the waist; Vaelthorn stopped short at the shoulders and heels; the top of a thigh showed on a stride; Faesaral's
  tilted cuff let the wrist's edge through; Luxumbra's head is set corner forward, so the wearer's own square head isn't
  drawn under it (`SymbioteSuitRenderer.hidesWearerHead`).
- **Febris and Nexus stand on their own joints** (`JOINTED_BODY`, `submitJointed`): whole bodies with no animations of
  their own, they were hung piece by piece on the wearer's shorter limbs and came apart at the waist. Their arms, legs,
  elbows and knees turn with the wearer's, the wearer's own body is hidden, and all four of Febris's legs are drawn.
- **All-Black has a head**: a closed war helm in the suit's own plates, with lit slits for eyes
  (`tools/gen_all_black_head.py`; it uses the suit's texture as it is, so the reveal covers it too).
- **First person**: Living Armor's arm was drawn beside the hand, not on it, and so were the strands that crawl over it.
  Both are taken to the arm now (`WebSymbioteHand`).
- Looked over in offline renders, standing and walking; not played. Look first at the arm in first person.
