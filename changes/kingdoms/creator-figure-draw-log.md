# debug log of what is drawn on the creator figure
- **Grey leg box hunt**: while MCA's character creator is open, every model drawn on its figure goes into the log once,
  with its tint and whether it draws on the right leg, the left leg or neither (and the widest box there). Lines start
  `[jaymoskingdoms/figure]`, after "Creator opened". For finding the grey box on the bare right leg; to come out once found.
- FigureDrawLog, McaFigureDrawLogMixin (ModelFeatureRenderer.prepareModel), McaPartCubesAccessor.
- Built; not played. Draws made outside prepareModel (single parts, custom geometry) are not logged.
