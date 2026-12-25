package com.jaymoskitchen.client.snow;

import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.client.snow.ClientPlatform;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.util.SnowmanBuilder;

public final class SnowmanPreview {
    private SnowmanPreview() {
    }

    public static void register() {
        ClientPlatform.onExtractLevel(SnowmanPreview::draw);
    }

    private static void draw() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || ClientCompat.hudHidden(mc)) {
            return;
        }
        if (!(mc.hitResult instanceof EntityHitResult ehr) || !(ehr.getEntity() instanceof BigSnowballEntity ball)) {
            return;
        }
        Vec3 hit = ehr.getLocation().subtract(ball.getX(), ball.getY(), ball.getZ());
        SnowmanBuilder.Preview p = SnowmanBuilder.preview((Level)mc.level, ball, (Player)mc.player, hit);
        if (p == null) {
            return;
        }
        float pulse = 0.75f + 0.25f * (float)Math.sin((double)((float)mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) * 0.3);
        int rgb = switch (p.hint()) {
            default -> throw new MatchException(null, null);
            case SnowmanBuilder.Hint.PLACE, SnowmanBuilder.Hint.PACK -> 0xFFFFFF;
            case SnowmanBuilder.Hint.SCRAPE -> 6342911;
            case SnowmanBuilder.Hint.BLOCKED, SnowmanBuilder.Hint.REMOVE -> 0xFF4040;
            case SnowmanBuilder.Hint.DECOR -> 16764992;
            case SnowmanBuilder.Hint.HEAD -> 16748576;
        };
        int stroke = (int)(pulse * 230.0f) << 24 | rgb;
        int fill = (int)(pulse * 50.0f) << 24 | rgb;
        Gizmos.cuboid((AABB)p.box(), (GizmoStyle)GizmoStyle.strokeAndFill((int)stroke, (float)2.5f, (int)fill));
    }
}

