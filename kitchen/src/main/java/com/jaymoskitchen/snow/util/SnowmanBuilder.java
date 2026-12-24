package com.jaymoskitchen.snow.util;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanEntity;
import com.jaymoskitchen.snow.entity.SnowmanModel;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.registry.ModEntities;
import com.jaymoskitchen.snow.registry.ModItems;
import com.jaymoskitchen.snow.registry.ModSounds;

public final class SnowmanBuilder {
    public static final int MAX_PARTS = 12;
    public static final float MIN_BASE = 1.0f;
    public static final float MIN_SMALL_BASE = 0.35f;
    public static final float MIN_SCRAPED = 0.25f;
    public static final double BALL_SNAP = 0.125;
    public static final double DECOR_SNAP = 0.0625;
    private static final int BUILD_COOLDOWN_TICKS = 4;
    public static boolean spamGuard = true;
    private static final Map<Player, Long> LAST_ACTION = new WeakHashMap<Player, Long>();

    private SnowmanBuilder() {
    }

    public static boolean handles(BigSnowballEntity ball, Player player) {
        if (ball.isStacked()) {
            return true;
        }
        if (ball.getState() != 0 || ball.isPile()) {
            return false;
        }
        ItemStack held = player.getMainHandItem();
        if (held.is(ItemTags.SHOVELS)) {
            return true;
        }
        boolean snowball = held.is(ModItems.SNOWBALL_CHUNK);
        if (player.isShiftKeyDown()) {
            return snowball && ball.getSize() >= 0.35f;
        }
        if (ball.getSize() < 1.0f) {
            return false;
        }
        return snowball || SnowmanModel.isHead(held.getItem()) || !held.isEmpty() && SnowmanModel.kindOf(held) != null;
    }

    public static InteractionResult interact(ServerLevel world, BigSnowballEntity ball, Player player, Vec3 hit) {
        ItemStack held = player.getMainHandItem();
        boolean stacked = ball.isStacked();
        if (!SnowmanBuilder.handles(ball, player)) {
            return InteractionResult.PASS;
        }
        long now = world.getGameTime();
        Long last = LAST_ACTION.get(player);
        if (spamGuard && last != null && now - last < 4L && now >= last) {
            return InteractionResult.SUCCESS;
        }
        LAST_ACTION.put(player, now);
        if (held.is(ItemTags.SHOVELS)) {
            SnowmanBuilder.shovel(world, ball, player, held, hit);
            return InteractionResult.SUCCESS;
        }
        if (held.is(ModItems.SNOWBALL_CHUNK)) {
            SnowmanBuilder.stackOn(world, ball, player, held, hit);
            return InteractionResult.SUCCESS;
        }
        if (SnowmanModel.isHead(held.getItem()) && !player.isShiftKeyDown()) {
            SnowmanBuilder.bringToLife(world, ball, player, held, hit);
            return InteractionResult.SUCCESS;
        }
        if (!stacked) {
            if (SnowmanModel.kindOf(held) != null && !held.isEmpty() && !held.is(ModItems.SNOWBALL_CHUNK)) {
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }
        if (held.isEmpty()) {
            if (player.isShiftKeyDown()) {
                SnowmanBuilder.removeDecor(world, ball, player, hit);
            } else if (SnowmanBuilder.hasBallOnTop(world, ball)) {
            } else {
                ball.unstack();
                ball.click(player, InteractionHand.MAIN_HAND);
            }
            return InteractionResult.SUCCESS;
        }
        if (!player.isShiftKeyDown() && SnowmanModel.kindOf(held) != null) {
            SnowmanBuilder.addDecor(world, ball, player, held, hit);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.SUCCESS;
    }

    public static Vec3 spotOnTop(BigSnowballEntity under, Vec3 hit, float size) {
        float s = under.getSize();
        double ox = 0.0;
        double oz = 0.0;
        if (hit.y > (double)s - 0.1) {
            double lim = (double)(s / 2.0f) * 0.95;
            double middle = Math.min((double)s * 0.1, 0.15);
            ox = Compat.clamp(SnowmanBuilder.snap(hit.x, 0.125), -lim, lim);
            oz = Compat.clamp(SnowmanBuilder.snap(hit.z, 0.125), -lim, lim);
            if (Math.abs(hit.x) < middle) {
                ox = 0.0;
            }
            if (Math.abs(hit.z) < middle) {
                oz = 0.0;
            }
        }
        return new Vec3(under.getX() + ox, under.getY() + (double)s, under.getZ() + oz);
    }

    public static AABB ballBox(Vec3 at, float size) {
        return new AABB(at.x - (double)(size / 2.0f), at.y, at.z - (double)(size / 2.0f), at.x + (double)(size / 2.0f), at.y + (double)size, at.z + (double)(size / 2.0f));
    }

    public static boolean hasRoom(Level world, Vec3 at, float size) {
        AABB box = SnowmanBuilder.ballBox(at, size).deflate(0.0, 0.01, 0.0);
        return world.noCollision(box) && world.getEntitiesOfClass(BigSnowballEntity.class, box.deflate(0.05), b -> b.isStacked() || b.getSize() >= 0.75f).isEmpty();
    }

    private static double snap(double v, double step) {
        return (double)Math.round(v / step) * step;
    }

    private static void stackOn(ServerLevel world, BigSnowballEntity under, Player player, ItemStack held, Vec3 hit) {
        float size = SnowballChunkItem.getSize(held);
        List<BigSnowballEntity> all = SnowmanBuilder.structure(world, under);
        if (all.size() >= 12) {
            return;
        }
        Vec3 at = SnowmanBuilder.spotOnTop(under, hit, size);
        if (!SnowmanBuilder.hasRoom((Level)world, at, size)) {
            return;
        }
        BigSnowballEntity ball = new BigSnowballEntity((Level)world, at.x, at.y, at.z);
        ball.setSize(size);
        ball.setPacked(SnowballChunkItem.isPacked(held));
        ball.stackOn(under);
        ball.setBuilder(player.getUUID());
        under.makeStackBase();
        world.addFreshEntity((Entity)ball);
        held.consume(1, (LivingEntity)player);
        if (held.isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), at.x, at.y, at.z, 15 + (int)(size * 10.0f), (double)size * 0.4, 0.1, (double)size * 0.4, 0.08);
        world.playSound(null, at.x, at.y, at.z, BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 0.8f);
        world.playSound(null, at.x, at.y, at.z, ModSounds.SNOW_CRUNCH_LOUD, SoundSource.PLAYERS, 1.0f, 0.9f);
    }

    public static boolean hasBallOnTop(ServerLevel world, BigSnowballEntity ball) {
        return !SnowmanBuilder.ballsOnTop(world, ball).isEmpty();
    }

    public static List<BigSnowballEntity> ballsOnTop(ServerLevel world, BigSnowballEntity ball) {
        AABB above = ball.getBoundingBox().inflate(0.0, 0.0, 0.0).expandTowards(0.0, 0.2, 0.0).move(0.0, (double)ball.getSize() - 0.1, 0.0).inflate(5.0, 0.0, 5.0);
        return world.getEntitiesOfClass(BigSnowballEntity.class, above, b -> b != ball && b.isStacked() && ball.getUUID().equals(b.getStackBelow()));
    }

    public static List<BigSnowballEntity> structure(ServerLevel world, BigSnowballEntity any) {
        BigSnowballEntity b;
        Entity entity;
        BigSnowballEntity root = any;
        for (int i = 0; i < 64 && root.getStackBelow() != null && (entity = world.getEntity(root.getStackBelow())) instanceof BigSnowballEntity && !(b = (BigSnowballEntity)entity).isRemoved(); ++i) {
            root = b;
        }
        ArrayList<BigSnowballEntity> out = new ArrayList<BigSnowballEntity>();
        ArrayDeque<BigSnowballEntity> todo = new ArrayDeque<BigSnowballEntity>();
        todo.add(root);
        while (!todo.isEmpty() && out.size() < 64) {
            BigSnowballEntity b2 = (BigSnowballEntity)(todo.poll());
            if (out.contains(b2)) continue;
            out.add(b2);
            todo.addAll(SnowmanBuilder.ballsOnTop(world, b2));
        }
        return out;
    }

    public static float[] faceSpot(BigSnowballEntity ball, Vec3 hit) {
        float s = ball.getSize();
        float h = s / 2.0f;
        float rx = (float)hit.x;
        float ry = (float)(hit.y - (double)h);
        float rz = (float)hit.z;
        float ax = Math.abs(rx);
        float ay = Math.abs(ry);
        float az = Math.abs(rz);
        float nx = 0.0f;
        float ny = 0.0f;
        float nz = 0.0f;
        float x = (float)SnowmanBuilder.snap(rx, 0.0625);
        float y = (float)SnowmanBuilder.snap(ry, 0.0625);
        float z = (float)SnowmanBuilder.snap(rz, 0.0625);
        if (ax >= ay && ax >= az) {
            nx = Math.signum(rx);
            x = nx * h;
        } else if (ay >= az) {
            ny = Math.signum(ry);
            y = ny * h;
        } else {
            nz = Math.signum(rz);
            z = nz * h;
        }
        return new float[]{Compat.clamp(x, -h, h), Compat.clamp(y, -h, h), Compat.clamp(z, -h, h), nx, ny, nz};
    }

    public static SnowmanModel.@Nullable Decor decorAt(BigSnowballEntity ball, Vec3 hit) {
        List<SnowmanModel.Decor> list = ball.decorView();
        if (list.isEmpty()) {
            return null;
        }
        float[] f = SnowmanBuilder.faceSpot(ball, hit);
        double reach = Math.max(0.3, (double)ball.getSize() * 0.25);
        SnowmanModel.Decor best = null;
        double bestD = reach * reach;
        for (SnowmanModel.Decor d : list) {
            double dd = SnowmanBuilder.sq(d.x() - f[0]) + SnowmanBuilder.sq(d.y() - f[1]) + SnowmanBuilder.sq(d.z() - f[2]);
            if (!(dd <= bestD)) continue;
            bestD = dd;
            best = d;
        }
        return best;
    }

    private static float halfWidth(SnowmanModel.@Nullable Kind kind) {
        if (kind == null) {
            return 0.1f;
        }
        return switch (kind) {
            default -> throw new MatchException(null, null);
            case SnowmanModel.Kind.COAL -> 0.1f;
            case SnowmanModel.Kind.CARROT -> 0.08f;
            case SnowmanModel.Kind.STICK -> 0.05f;
            case SnowmanModel.Kind.BLOCK -> 0.16f;
            case SnowmanModel.Kind.SCARF -> 0.0f;
        };
    }

    public static AABB decorBox(BigSnowballEntity ball, SnowmanModel.@Nullable Kind kind, float x, float y, float z, float nx, float ny, float nz) {
        float s = ball.getSize();
        float k = SnowmanModel.decorScale(s);
        Vec3 c = ball.position().add((double)x, (double)(s / 2.0f + y), (double)z);
        if (kind == SnowmanModel.Kind.SCARF) {
            double w = (double)(s / 2.0f) + 0.05 * (double)k;
            double sy = ball.getY() + (double)(s / 2.0f) + (double)y;
            return new AABB(ball.getX() - w, sy - 0.09 * (double)k, ball.getZ() - w, ball.getX() + w, sy + 0.09 * (double)k, ball.getZ() + w);
        }
        double r = Math.max(0.03, (double)(SnowmanBuilder.halfWidth(kind) * k));
        double out = (kind == SnowmanModel.Kind.CARROT ? 0.6 : (kind == SnowmanModel.Kind.STICK ? 1.1 : (kind == SnowmanModel.Kind.BLOCK ? 0.25 : 0.1))) * (double)k;
        AABB box = new AABB(c.x - r, c.y - r, c.z - r, c.x + r, c.y + r, c.z + r);
        return box.expandTowards((double)nx * out, (double)ny * out, (double)nz * out);
    }

    public static float[] decorSpot(BigSnowballEntity ball, SnowmanModel.@Nullable Kind kind, Vec3 hit) {
        float[] f = SnowmanBuilder.faceSpot(ball, hit);
        if (kind == SnowmanModel.Kind.SCARF && f[4] != 0.0f) {
            f[3] = 0.0f;
            f[4] = 0.0f;
            f[5] = 1.0f;
            f[1] = ball.getSize() * 0.3f;
        }
        return f;
    }

    public static @Nullable String decorBlocked(Level world, BigSnowballEntity ball, SnowmanModel.@Nullable Kind kind, float[] f) {
        if (kind == SnowmanModel.Kind.SCARF) {
            return null;
        }
        float k = SnowmanModel.decorScale(ball.getSize());
        float mine = SnowmanBuilder.halfWidth(kind) * k;
        for (SnowmanModel.Decor d : ball.decorView()) {
            SnowmanModel.Kind theirKind = SnowmanModel.kindOf(d.item());
            if (theirKind == SnowmanModel.Kind.SCARF || d.nx() != f[3] || d.ny() != f[4] || d.nz() != f[5]) continue;
            double min = (double)(mine + SnowmanBuilder.halfWidth(theirKind) * k) * 0.95;
            if (!(SnowmanBuilder.sq(d.x() - f[0]) + SnowmanBuilder.sq(d.y() - f[1]) + SnowmanBuilder.sq(d.z() - f[2]) < min * min)) continue;
            return "Something's already there.";
        }
        Vec3 p = ball.position().add((double)f[0] + (double)f[3] * 0.05, (double)(ball.getSize() / 2.0f + f[1]) + (double)f[4] * 0.05, (double)f[2] + (double)f[5] * 0.05);
        if (!world.getEntitiesOfClass(BigSnowballEntity.class, new AABB(p, p).inflate(0.01), b -> b != ball && b.isStacked()).isEmpty()) {
            return "That spot is covered by another ball.";
        }
        return null;
    }

    public static boolean looksCovered(Level world, BigSnowballEntity ball) {
        float s = ball.getSize();
        AABB above = new AABB(ball.getX() - (double)(s / 2.0f), ball.getY() + (double)s - 0.1, ball.getZ() - (double)(s / 2.0f), ball.getX() + (double)(s / 2.0f), ball.getY() + (double)s + 0.1, ball.getZ() + (double)(s / 2.0f));
        return !world.getEntitiesOfClass(BigSnowballEntity.class, above, b -> b != ball && b.isStacked() && Math.abs(b.getY() - (ball.getY() + (double)s)) < 0.05).isEmpty();
    }

    public static @Nullable Preview preview(Level world, BigSnowballEntity ball, Player player, Vec3 hit) {
        if (!SnowmanBuilder.handles(ball, player)) {
            return null;
        }
        ItemStack held = player.getMainHandItem();
        boolean sneaking = player.isShiftKeyDown();
        if (held.is(ItemTags.SHOVELS)) {
            SnowmanModel.Decor d;
            float s = ball.getSize();
            if (sneaking) {
                float to = SnowmanBuilder.packedSize(s);
                boolean ok = to > s && SnowmanBuilder.hasPackSnow(player) && SnowmanBuilder.roomToGrow(world, ball, to);
                return new Preview(ok ? Hint.PACK : Hint.BLOCKED, SnowmanBuilder.ballBox(ball.position(), Math.max(to, s)));
            }
            if (ball.isStacked() && (d = SnowmanBuilder.decorAt(ball, hit)) != null) {
                return new Preview(Hint.REMOVE, SnowmanBuilder.decorBox(ball, SnowmanModel.kindOf(d.item()), d.x(), d.y(), d.z(), d.nx(), d.ny(), d.nz()).inflate(0.03));
            }
            float to = SnowmanBuilder.scrapedSize(s);
            if (to < 0.25f) {
                return SnowmanBuilder.looksCovered(world, ball) ? new Preview(Hint.BLOCKED, ball.getBoundingBox().inflate(0.03)) : new Preview(Hint.REMOVE, ball.getBoundingBox().inflate(0.03));
            }
            return new Preview(Hint.SCRAPE, SnowmanBuilder.ballBox(ball.position(), to));
        }
        if (held.is(ModItems.SNOWBALL_CHUNK)) {
            float size = SnowballChunkItem.getSize(held);
            Vec3 at = SnowmanBuilder.spotOnTop(ball, hit, size);
            return new Preview(SnowmanBuilder.hasRoom(world, at, size) ? Hint.PLACE : Hint.BLOCKED, SnowmanBuilder.ballBox(at, size));
        }
        if (SnowmanModel.isHead(held.getItem()) && !sneaking) {
            if (!ball.isStacked() || SnowmanBuilder.looksCovered(world, ball)) {
                return null;
            }
            float ps = Math.max(0.4f, ball.getSize() * 0.85f);
            return new Preview(Hint.HEAD, SnowmanBuilder.ballBox(SnowmanBuilder.spotOnTop(ball, hit, ps), ps));
        }
        if (!ball.isStacked()) {
            return null;
        }
        if (held.isEmpty() && sneaking) {
            SnowmanModel.Decor d = SnowmanBuilder.decorAt(ball, hit);
            return d == null ? null : new Preview(Hint.REMOVE, SnowmanBuilder.decorBox(ball, SnowmanModel.kindOf(d.item()), d.x(), d.y(), d.z(), d.nx(), d.ny(), d.nz()).inflate(0.03));
        }
        if (held.isEmpty() || sneaking) {
            return null;
        }
        SnowmanModel.Kind kind = SnowmanModel.kindOf(held);
        if (kind == null) {
            return null;
        }
        float[] f = SnowmanBuilder.decorSpot(ball, kind, hit);
        Hint hint = SnowmanBuilder.decorBlocked(world, ball, kind, f) == null ? Hint.DECOR : Hint.BLOCKED;
        return new Preview(hint, SnowmanBuilder.decorBox(ball, kind, f[0], f[1], f[2], f[3], f[4], f[5]));
    }

    private static void addDecor(ServerLevel world, BigSnowballEntity ball, Player player, ItemStack held, Vec3 hit) {
        float[] f;
        List<SnowmanModel.Decor> list = ball.getDecor();
        if (list.size() >= 24) {
            return;
        }
        SnowmanModel.Kind kind = SnowmanModel.kindOf(held);
        String why = SnowmanBuilder.decorBlocked((Level)world, ball, kind, f = SnowmanBuilder.decorSpot(ball, kind, hit));
        if (why != null) {
            return;
        }
        String id = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
        if (kind == SnowmanModel.Kind.SCARF) {
            for (SnowmanModel.Decor d : List.copyOf(list)) {
                if (SnowmanModel.kindOf(d.item()) != SnowmanModel.Kind.SCARF) continue;
                list.remove(d);
                if (player.isCreative()) continue;
                Compat.giveBack(player, new ItemStack((ItemLike)BuiltInRegistries.ITEM.getValue(Identifier.parse((String)d.item()))));
            }
        }
        list.add(new SnowmanModel.Decor(id, 0, f[0], f[1], f[2], f[3], f[4], f[5]));
        ball.setDecor(list);
        ball.setBuilder(player.getUUID());
        held.consume(1, (LivingEntity)player);
        Vec3 at = ball.position().add((double)f[0], (double)(ball.getSize() / 2.0f + f[1]), (double)f[2]);
        world.playSound(null, at.x, at.y, at.z, BlockSounds.SNOW_HIT, SoundSource.PLAYERS, 1.0f, 1.2f);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 4, 0.1, 0.1, 0.1, 0.01);
    }

    private static boolean removeDecor(ServerLevel world, BigSnowballEntity ball, Player player, Vec3 hit) {
        SnowmanModel.Decor best = SnowmanBuilder.decorAt(ball, hit);
        if (best == null) {
            return false;
        }
        List<SnowmanModel.Decor> list = ball.getDecor();
        if (!list.remove(best)) {
            return false;
        }
        ball.setDecor(list);
        Item item = (Item)BuiltInRegistries.ITEM.getValue(Identifier.parse((String)best.item()));
        if (!player.isCreative()) {
            Compat.giveBack(player, new ItemStack((ItemLike)item));
        }
        world.playSound(null, ball.getX(), ball.getY() + (double)(ball.getSize() / 2.0f), ball.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 1.2f);
        return true;
    }

    private static float shovelStep(float size) {
        return size < 2.0f ? 0.125f : 0.25f;
    }

    public static float scrapedSize(float size) {
        return size - SnowmanBuilder.shovelStep(size - 0.001f);
    }

    public static float packedSize(float size) {
        return Math.min(10.0f, size + SnowmanBuilder.shovelStep(size));
    }

    public static boolean hasPackSnow(Player player) {
        return player.isCreative() || SnowmanBuilder.packSnowSlot(player) >= 0;
    }

    private static int packSnowSlot(Player player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); ++i) {
            ItemStack s = inv.getItem(i);
            if (s.is(Items.SNOWBALL)) {
                return i;
            }
            if (!s.is(ModItems.SNOWBALL_CHUNK) || SnowballChunkItem.isTwoHanded(s)) continue;
            return i;
        }
        return -1;
    }

    public static boolean roomToGrow(Level world, BigSnowballEntity ball, float to) {
        return world.noBlockCollision(null, SnowmanBuilder.ballBox(ball.position(), to).deflate(0.02));
    }

    private static void shovel(ServerLevel world, BigSnowballEntity ball, Player player, ItemStack shovel, Vec3 hit) {
        float s = ball.getSize();
        Vec3 mid = ball.position().add(0.0, (double)(s / 2.0f), 0.0);
        BlockParticleOption snowBits = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
        if (player.isShiftKeyDown()) {
            float to = SnowmanBuilder.packedSize(s);
            if (to <= s) {
                return;
            }
            if (!SnowmanBuilder.roomToGrow((Level)world, ball, to)) {
                return;
            }
            if (!player.isCreative()) {
                int slot = SnowmanBuilder.packSnowSlot(player);
                if (slot < 0) {
                    return;
                }
                player.getInventory().getItem(slot).shrink(1);
            }
            SnowmanBuilder.resize(world, ball, to);
            shovel.hurtAndBreak(1, (LivingEntity)player, EquipmentSlot.MAINHAND);
            world.sendParticles((ParticleOptions)snowBits, mid.x, mid.y, mid.z, 8 + (int)(to * 6.0f), (double)to * 0.4, (double)to * 0.4, (double)to * 0.4, 0.05);
            world.playSound(null, mid.x, mid.y, mid.z, BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 0.9f);
            world.playSound(null, mid.x, mid.y, mid.z, (Holder)SoundEvents.SHOVEL_FLATTEN, SoundSource.PLAYERS, 0.6f, 1.3f);
            return;
        }
        if (ball.isStacked() && SnowmanBuilder.removeDecor(world, ball, player, hit)) {
            shovel.hurtAndBreak(1, (LivingEntity)player, EquipmentSlot.MAINHAND);
            world.playSound(null, mid.x, mid.y, mid.z, (Holder)SoundEvents.SHOVEL_FLATTEN, SoundSource.PLAYERS, 0.7f, 1.4f);
            return;
        }
        float to = SnowmanBuilder.scrapedSize(s);
        if (to < 0.25f) {
            if (ball.isStacked() && SnowmanBuilder.hasBallOnTop(world, ball)) {
                return;
            }
            ball.unstack();
            ball.discard();
        } else {
            SnowmanBuilder.resize(world, ball, to);
        }
        if (!player.isCreative()) {
            Compat.giveBack(player, SnowballChunkItem.create(0.25f));
        }
        shovel.hurtAndBreak(1, (LivingEntity)player, EquipmentSlot.MAINHAND);
        Vec3 side = new Vec3(hit.x, 0.0, hit.z);
        side = side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize();
        world.sendParticles((ParticleOptions)snowBits, mid.x + side.x * (double)s / 2.0, mid.y, mid.z + side.z * (double)s / 2.0, 10, 0.15, 0.2, 0.15, 0.08);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, mid.x + side.x * (double)s / 2.0, mid.y, mid.z + side.z * (double)s / 2.0, 5, 0.1, 0.2, 0.1, 0.05);
        world.playSound(null, mid.x, mid.y, mid.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 0.9f, 1.1f);
        world.playSound(null, mid.x, mid.y, mid.z, (Holder)SoundEvents.SHOVEL_FLATTEN, SoundSource.PLAYERS, 0.6f, 1.2f);
    }

    /** {@code ball} becomes {@code to} across, its dressing with it; what stands on it moves up or down to match. */
    public static void resize(ServerLevel world, BigSnowballEntity ball, float to) {
        float from = ball.getSize();
        ArrayList<BigSnowballEntity> above = new ArrayList<BigSnowballEntity>();
        if (ball.isStacked()) {
            ArrayDeque<BigSnowballEntity> todo = new ArrayDeque<BigSnowballEntity>(SnowmanBuilder.ballsOnTop(world, ball));
            while (!todo.isEmpty() && above.size() < 64) {
                BigSnowballEntity b = (BigSnowballEntity)(todo.poll());
                if (b == ball || above.contains(b)) continue;
                above.add(b);
                todo.addAll(SnowmanBuilder.ballsOnTop(world, b));
            }
        }
        float k = to / from;
        ArrayList<SnowmanModel.Decor> scaled = new ArrayList<SnowmanModel.Decor>();
        for (SnowmanModel.Decor d : ball.decorView()) {
            scaled.add(new SnowmanModel.Decor(d.item(), d.part(), d.x() * k, d.y() * k, d.z() * k, d.nx(), d.ny(), d.nz()));
        }
        ball.setSize(to);
        if (!scaled.isEmpty()) {
            ball.setDecor(scaled);
        }
        double dy = to - from;
        for (BigSnowballEntity b : above) {
            b.setPos(b.getX(), b.getY() + dy, b.getZ());
        }
    }

    private static double sq(double v) {
        return v * v;
    }

    private static void bringToLife(ServerLevel world, BigSnowballEntity top, Player player, ItemStack held, Vec3 hit) {
        List<BigSnowballEntity> all = SnowmanBuilder.structure(world, top);
        if (all.size() < 2) {
            return;
        }
        if (SnowmanBuilder.hasBallOnTop(world, top)) {
            return;
        }
        float ps = Math.max(0.4f, top.getSize() * 0.85f);
        Vec3 spot = SnowmanBuilder.spotOnTop(top, hit, ps);
        if (SnowmanBuilder.awaken(world, all, player, BuiltInRegistries.ITEM.getKey(held.getItem()).toString(), spot, ps) == null) {
            return;
        }
        held.consume(1, (LivingEntity)player);
        world.sendParticles((ParticleOptions)ParticleTypes.HAPPY_VILLAGER, spot.x, spot.y + (double)(ps / 2.0f), spot.z, 15, (double)ps * 0.5, (double)ps * 0.5, (double)ps * 0.5, 0.0);
        world.playSound(null, spot.x, spot.y, spot.z, SoundEvents.PUMPKIN_CARVE, SoundSource.NEUTRAL, 1.5f, 1.0f);
    }

    /** The balls {@code all}, stacked, become one living snowman facing {@code player}; with {@code head} on it (at {@code spot}, {@code ps} across), or none. */
    public static @Nullable SnowmanEntity awaken(ServerLevel world, List<BigSnowballEntity> all, LivingEntity player, @Nullable String head, @Nullable Vec3 spot, float ps) {
        BigSnowballEntity root = all.getFirst();
        double dx = player.getX() - root.getX();
        double dz = player.getZ() - root.getZ();
        float yaw = (float)(Mth.atan2((double)dz, (double)dx) * 57.2957763671875) - 90.0f;
        float rad = yaw * ((float)Math.PI / 180);
        SnowmanModel model = new SnowmanModel();
        for (int i = 0; i < all.size(); ++i) {
            BigSnowballEntity b = all.get(i);
            Vector3f off = new Vector3f((float)(b.getX() - root.getX()), (float)(b.getY() - root.getY()), (float)(b.getZ() - root.getZ())).rotateY(rad);
            model.parts.add(new SnowmanModel.Part(off.x, off.y, off.z, b.getSize(), b.getId(), b.isPacked()));
            for (SnowmanModel.Decor decor : b.getDecor()) {
                Vector3f p = new Vector3f(decor.x(), decor.y(), decor.z()).rotateY(rad);
                Vector3f n = new Vector3f(decor.nx(), decor.ny(), decor.nz()).rotateY(rad);
                model.decor.add(new SnowmanModel.Decor(decor.item(), i, p.x, p.y, p.z, Math.round(n.x), Math.round(n.y), Math.round(n.z)));
            }
        }
        if (head != null && spot != null) {
            Vector3f h = new Vector3f((float)(spot.x - root.getX()), (float)(spot.y - root.getY()), (float)(spot.z - root.getZ())).rotateY(rad);
            model.head = new SnowmanModel.Head(head, h.x, h.y, h.z, ps);
        }
        SnowmanEntity snowman = SnowmanBuilder.stand(world, model, root.position(), yaw);
        if (snowman != null) {
            for (BigSnowballEntity b : all) {
                b.discard();
            }
        }
        return snowman;
    }

    /** A living snowman of two balls, {@code base} across at the foot, stands up out of the snow at {@code at}: stones for eyes, sticks for arms. */
    public static @Nullable SnowmanEntity raise(ServerLevel world, Vec3 at, float yaw, float base) {
        SnowmanModel model = new SnowmanModel();
        float top = base * 0.72f;
        model.parts.add(new SnowmanModel.Part(0.0f, 0.0f, 0.0f, base, world.getRandom().nextInt(1000), false));
        model.parts.add(new SnowmanModel.Part(0.0f, base, 0.0f, top, world.getRandom().nextInt(1000), false));
        for (int side = -1; side <= 1; side += 2) {
            model.decor.add(new SnowmanModel.Decor("minecraft:coal", 1, side * top * 0.2f, top * 0.12f, top / 2.0f, 0.0f, 0.0f, 1.0f));
            model.decor.add(new SnowmanModel.Decor("minecraft:stick", 0, side * base / 2.0f, base * 0.2f, 0.0f, side, 0.0f, 0.0f));
        }
        return SnowmanBuilder.stand(world, model, at, yaw);
    }

    private static @Nullable SnowmanEntity stand(ServerLevel world, SnowmanModel model, Vec3 c, float yaw) {
        SnowmanEntity snowman = (SnowmanEntity)ModEntities.SNOWMAN.create((Level)world, EntitySpawnReason.MOB_SUMMONED);
        if (snowman == null) {
            return null;
        }
        float base = model.baseSize();
        snowman.setPumpkin(model.head != null);
        snowman.snapTo(c.x, c.y, c.z, yaw, 0.0f);
        snowman.setYBodyRot(yaw);
        snowman.setYHeadRot(yaw);
        snowman.setModel(model);
        snowman.applySize();
        snowman.setPersistenceRequired();
        world.addFreshEntity((Entity)snowman);
        float f = model.height();
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.x, c.y + (double)(f / 2.0f), c.z, (int)(40.0f + f * 25.0f), (double)base * 0.5, (double)f * 0.4, (double)base * 0.5, 0.15);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, c.x, c.y + (double)(f / 2.0f), c.z, (int)(30.0f + f * 15.0f), (double)base * 0.7, (double)f * 0.5, (double)base * 0.7, 0.05);
        world.playSound(null, c.x, c.y, c.z, SoundEvents.SNOW_GOLEM_AMBIENT, SoundSource.NEUTRAL, 1.5f, Compat.clamp(1.3f - f * 0.08f, 0.5f, 1.3f));
        if (f >= 6.0f) {
            world.playSound(null, c.x, c.y, c.z, SoundEvents.IRON_GOLEM_REPAIR, SoundSource.NEUTRAL, 2.0f, 0.5f);
        }
        return snowman;
    }

    public static @Nullable SnowmanEntity nearestSnowman(ServerLevel world, Vec3 at, double range) {
        List list = world.getEntitiesOfClass(SnowmanEntity.class, new AABB(at, at).inflate(range), e -> true);
        return list.isEmpty() ? null : (SnowmanEntity)(list.getFirst());
    }

    public record Preview(Hint hint, AABB box) {
    }

    public static enum Hint {
        PLACE,
        BLOCKED,
        DECOR,
        HEAD,
        REMOVE,
        SCRAPE,
        PACK;

    }
}

