# The tide no longer freezes the server at a chunk's edge
- **Freezes at sea**: when the tide set water at the edge of a chunk, the blue-ice check (water beside blue ice turns to
  brittle ice) read the next chunk over, and if that chunk was still being made the server sat about 5 s waiting for
  it. The check now only looks at sides whose land is made and loaded; water by blue ice in land not made yet freezes
  the next time it's placed.
- `IceCaves.freezeOnBlueIce`. Built; not played.
