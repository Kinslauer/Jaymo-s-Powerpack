# darktide rework 1 - hide 3D hair in first-person FOV
- **First-person hair clip fix (`IhgHair`)**: skip drawing Immersive Hair Growth 3D hair on the local player's own first-person camera body (`LivingEntityRenderStateAccess.isCameraEntity`, `FirstPersonMode.isFirstPersonPass`, or `model.head.skipDraw`) so hair never clips across the screen during swings and movement while keeping inventory and salon previews intact.
- Built (`compileJava compileClientJava`); not played.
