# Lakes slope down to lower land instead of standing as a wall of water
- Dynamic Waters (`ports/dynamicwaters`): a lake whose surface stood more than a few blocks above the land beside it
  built no bank there, so at a chunk edge its water stood as a sheer wall dropping into the valley (Andy's clip,
  2026-12-09: a lake at y 82 beside a valley at y 73, x 1120 z 224). Land like that now gets a grassy berm that holds
  the lake: as high as the water right beside it, a block lower for each block out, up to 16 blocks out
  (`LakeHollows.bermTop`, used by `HydrologyManager`'s lake shore step). Both chunks at a lake's edge work out the
  same berm. Only newly made chunks change; the wall already in the server world stays.
- Built; not played.
