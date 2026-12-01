# Meters: the last bar fills and brightens
- **Three-bar holds and five-segment gauges** (Watched, reviving, lifting, untying, ink, heat, fuel and the rest drawn by
  `HudBars`): the last bar of a full meter now turns its bright full colour. Before, a float rounding slip left it at
  0.99999994 of full, so it stayed in the dim filling colour forever.
- The bar's easing now snaps the last 1% to where it is going, so a meter that reaches full shows full straight away.
- The execution bars (`FinisherClient`) were never affected: they count whole ticks.
- Built; not played.
