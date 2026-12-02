// From Butterfly API (MIT License, Copyright (c) 2026 Moth; github.com/Moth-SKW/Butterfly-API-1.21.11, LICENSE-butterfly-api),
// trimmed to what Tempestra uses so the port needs no extra jar.
package moth.tempestra.math;

import java.util.Objects;
import net.minecraft.world.phys.Vec3;

public record Basis3(Vec3 forward, Vec3 right, Vec3 up) {
    public static Basis3 fromForward(Vec3 forward) {
        Vec3 safeForward = Vecs.safeNormalize(Objects.requireNonNull(forward, "forward"), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 seed = Math.abs(safeForward.y) > 0.999D
                ? new Vec3(1.0D, 0.0D, 0.0D)
                : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 right = Vecs.safeNormalize(seed.cross(safeForward), new Vec3(1.0D, 0.0D, 0.0D));
        Vec3 up = Vecs.safeNormalize(safeForward.cross(right), new Vec3(0.0D, 1.0D, 0.0D));
        return new Basis3(safeForward, right, up);
    }

    public Vec3 radial(double angleRadians, double radius) {
        return right.scale(Math.cos(angleRadians) * radius)
                .add(up.scale(Math.sin(angleRadians) * radius));
    }
}
