# drag slowness by body size and strength
- **Downed dragging (`Carry`)**: dragging a downed player or mob now scales your movement penalty by the dragged body's standing volume relative to yours (`DRAG_FREE_RATIO`, `DRAG_RATIO_STEP`, `DRAG_WEIGHT_PER_LEVEL`, `DRAG_BRAWN_RELIEF`, `DRAG_WEIGHT_MAX`) and reduces it by your brawn (via `KitchenCompat.brawn`, falling back to Strength and scale). Bodies no larger than you add no drag penalty; larger bodies slow you more, refreshed periodically while dragging (for both player and NPC draggers). Gravity users remain unaffected.
- Built; not played.
