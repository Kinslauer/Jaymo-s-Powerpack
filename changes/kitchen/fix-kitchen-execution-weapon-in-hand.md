# Executions keep the weapon in the hand that swings it
- **Executions (Vanilla+)**: the weapon now stays in your hand through an execution. Before, the arm went up for the
  wind-up and came down empty while the weapon stayed down by your hip, where the plain standing arm holds it (Andy's
  clip: an iron axe on a downed zombie, under the execution camera).
- Cause: the held item is placed by a render layer from the arm as the renderer animates it just before the layers, and
  Kitchen laid its combat poses only later, when the body is drawn. Reason (Powers) has laid them at both points since
  `PoseLayersLivingEntityRendererMixin`; the Vanilla+ port of executions (#3111) didn't bring that pass.
- New `CombatPoses` (grapple, finisher, guard line, armed stance, attention, flinch over a stance) laid at both points:
  `ArmedModelFeatureRendererMixin` (as before) and the new `PoseLayersLivingEntityRendererMixin`. So a weapon held in a
  fighting stance, a guard or a grapple blow follows the arm too, for players and armed mobs.
- Built in CI; not played.
