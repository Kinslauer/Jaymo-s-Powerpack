package com.jaymoskitchen.client.snow.frost;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.item.SnowballChunkItem;

public final class EngulfClient {
    private static final Map<Integer, Info> BY_ENTITY = new HashMap<Integer, Info>();

    private EngulfClient() {
    }

    public static void set(int entityId, boolean on, int ballId, Quaternionfc local) {
        if (on) {
            BY_ENTITY.put(entityId, new Info(ballId, new Quaternionf(local)));
        } else {
            BY_ENTITY.remove(entityId);
        }
    }

    public static void clear() {
        BY_ENTITY.clear();
    }

    public static Quaternionf orientation(Level world, int entityId, float tickProgress) {
        Entity entity;
        Info info = BY_ENTITY.get(entityId);
        if (info == null) {
            return null;
        }
        if (info.ballId >= 0 && (entity = world.getEntity(info.ballId)) instanceof BigSnowballEntity) {
            BigSnowballEntity ball = (BigSnowballEntity)entity;
            return ball.lastRollRot.slerp((Quaternionfc)ball.rollRot, tickProgress, new Quaternionf()).mul((Quaternionfc)info.local);
        }
        return new Quaternionf((Quaternionfc)info.local);
    }

    public static float cameraDepth(Minecraft client) {
        float half;
        if (client.level == null) {
            return -100.0f;
        }
        Vec3 cam = ClientCompat.camera(client).position();
        float best = -100.0f;
        Vector3f rel = new Vector3f();
        Quaternionf inverse = new Quaternionf();
        for (BigSnowballEntity ball : client.level.getEntitiesOfClass(BigSnowballEntity.class, new AABB(cam, cam).inflate(8.0), b -> b.getSize() >= 1.0f && b.getState() != 1 && !b.isPile())) {
            half = ball.getSize() / 2.0f;
            rel.set((float)(cam.x - ball.getX()), (float)(cam.y - ball.getY() - (double)half), (float)(cam.z - ball.getZ()));
            inverse.set((Quaternionfc)ball.rollRot).conjugate().transform(rel);
            best = Math.max(best, half - Math.max(Math.abs(rel.x), Math.max(Math.abs(rel.y), Math.abs(rel.z))));
        }
        for (Player carrier : client.level.players()) {
            if (!SnowballChunkItem.isTwoHanded(carrier.getMainHandItem()) || carrier.distanceToSqr(cam) > 400.0) continue;
            half = SnowballChunkItem.getSize(carrier.getMainHandItem()) / 2.0f;
            double dx = cam.x - carrier.getX();
            double dy = cam.y - (carrier.getEyeY() + 0.4 + (double)half);
            double dz = cam.z - carrier.getZ();
            best = Math.max(best, half - (float)Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))));
        }
        return best;
    }

    private record Info(int ballId, Quaternionf local) {
    }
}

