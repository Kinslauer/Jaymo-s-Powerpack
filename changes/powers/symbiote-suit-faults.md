# the suits' faults: bare arms, gaps at the waist, and the All-Black won from Xanu
- **Sleeves lie on the arms** (Ravok, Agent, Negative, Vaelthorn, Golden Knight, Hyperion, All-Black, and the nano
  suit): a strip of the wearer's arm showed down the outside. A model's right is Minecraft's left, so its arms and
  legs went on inside out, by pivots that don't all sit on the joints. They go on the matching side now, lined up by the
  limb's main box (`SymbioteBbModel.matchPlayerPart`, `limbAnchorX`). The nano blade stays on the right arm.
- **No lines of skin between the pieces**: Ravok's, Negative's and Golden Knight's bodies hung a pixel high and left a
  line at the waist; Vaelthorn stopped short at the shoulders and heels; the top of a thigh showed on a stride.
- **Febris and Nexus stand on their own joints** (`JOINTED_BODY`, `submitJointed`): whole bodies with no animations of
  their own, they were hung piece by piece on the wearer's shorter limbs and came apart at the waist. Their arms, legs,
  elbows and knees turn with the wearer's, the wearer's own body is hidden, and all four of Febris's legs are drawn.
- **The All-Black is the prize for beating Xanu** (Andy: it "should be a reward for beating xanu", and it "isnt supposed to
  have a helmet"): whoever drew his blood has it for good when he goes down (`AllBlack`, `ReefKing.beaten`). It's their
  Living Armor from then on, wherever they are, over a black or red symbiote, in first person too. The wearer's own head
  stays bare. A switch in the symbiote's Settings puts it away; the switch is only there once it's won. Mobs don't wear it
  any more: wither skeletons take Reaper and the heavily armoured take Juggernaut. Op test:
  `/blackshell allblack`.
- **Luxumbra and Faesaral are gone** (Andy). In their place: Nyctus for a host with Darktide, Vespera for one with Dawn,
  Eclipse for the Ascended with a black symbiote; and for the young Agent (black), Negative (white) or Maul (red).
- **First person**: Living Armor's arm was drawn beside the hand, not on it, and so were the strands that crawl over it.
  Both are taken to the arm now (`WebSymbioteHand`).
- Looked over in offline renders, standing and walking; not played. Look first at the arm in first person.
