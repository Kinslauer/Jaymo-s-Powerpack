# Immersive Snow Reloaded downloads again
- **Build fix**: Immersive Snow Reloaded's Modrinth project was renamed Immersive Seasons (slug `immersive-seasons`, same project `kuvkkZCQ`), and the old `maven.modrinth:immersive-snow-reloaded` path now returns 404, which failed every fresh Build Powers. `build.gradle` now pulls the same pinned version (`HBnBf0gs`, 2.2.1+26.1-fabric) under the new slug; the jar and `SnowProcessChunkMixin` are unchanged.
- Built (`./gradlew compileJava compileClientJava --refresh-dependencies`); not played.
