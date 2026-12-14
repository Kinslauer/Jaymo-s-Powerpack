# debug log: which layer draws what on the creator figure, and its pictures
- **Grey leg box hunt, second look**: the first log showed no model drawing on the figure's right leg alone, so the box
  comes from elsewhere. While MCA's character creator is open, every drawing the figure's renderer and each of its layers
  asks for (a model, a single part with its boxes, shapes of its own, an item) is logged once, named by the layer that
  asked, with the picture it is drawn from. Each picture is saved as a .png under `debug/figure/` in the game folder, the
  ones made in game (MCA's stitched skins, downloaded skins) included.
- FigureDrawLog (watch, enter, leave, save), McaFigureLayerLogMixin (LivingEntityRenderer.submit and its layer calls),
  McaRenderTypeSetupAccessor, McaRenderSetupTexturesAccessor.
- Built; not played. Only for the creator's figure; to come out once the box is found.
