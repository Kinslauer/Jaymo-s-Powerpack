// From Butterfly API (MIT License, Copyright (c) 2026 Moth; github.com/Moth-SKW/Butterfly-API-1.21.11, LICENSE-butterfly-api),
// trimmed to what Tempestra uses so the port needs no extra jar.
package moth.tempestra.math;

import net.minecraft.world.phys.Vec3;

public final class Vecs {
    private static final double EPSILON_SQUARED = Scalars.EPSILON * Scalars.EPSILON;

    private Vecs() {
    }

    public static Vec3 safeNormalize(Vec3 vector, Vec3 fallback) {
        double lengthSquared = lengthSquared(vector);
        if (lengthSquared <= EPSILON_SQUARED) {
            return fallback;
        }
        return vector.scale(1.0D / Math.sqrt(lengthSquared));
    }

    public static Vec3 withY(Vec3 vector, double y) {
        return new Vec3(vector.x, y, vector.z);
    }

    public static double lengthSquared(Vec3 vector) {
        return vector.x * vector.x + vector.y * vector.y + vector.z * vector.z;
    }
}
