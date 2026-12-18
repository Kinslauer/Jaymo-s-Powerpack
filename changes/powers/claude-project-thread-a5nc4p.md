# held heads and limbs stay in the hand
- **Held parts no longer jump about**: a severed head or limb in your hand (Carry.PART) was snapped by the server's position updates to where the server had your hand, a moment late and facing the server's way, so it flicked between two spots. Held, the client now ignores the server's moves (SeveredPart#createInterpolationHandler) and draws it where your hand is that frame (SeveredPart#heldAt, SeveredPartRenderer).
- Built; not played.
