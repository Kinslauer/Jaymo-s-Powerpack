package com.jaymospowers.client.fishing;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.fishing.FishRun;
import com.jaymospowers.fishing.FishTackle;
import com.jaymospowers.fishing.HookBait;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * (Andy, of Actually 3D Stuff: "i like how the fishing rod animates") The line, float and hook of a rod held with its line
 * in hang from the rod's tip: straight down however the rod is tilted, swinging as its holder turns, walks, jumps and
 * lands, with whatever bait is on the hook. Every rod, in every hand: your own view, your body, other players and
 * villagers. The tighter the rod's drag (sneak + scroll), the less it sways.
 * <p>
 * The held models carry no line of their own (the item definitions; {@code HeldRodModelMixin} for the plain rod). As a
 * rod hand's item state is filled it's marked here with who holds it ({@link #armed}, {@link #hands}); when it's drawn,
 * {@link #layer} notes where the tip lands and {@link #submitted} draws the rest there. Poses are camera-relative and
 * square to the world then, so down is down. A line that's out is the hook's own ({@link HangingLine}): nothing here is
 * drawn from the cast until it's back in, so a fight is untouched.
 */
public final class RodSwing {
    /** The float and hook: the game's own bobber (8 px square), and the texel its top hangs from. */
    private static final Identifier FLOAT = Identifier.withDefaultNamespace("textures/entity/fishing/fishing_hook.png");
    private static final float FLOAT_TEXELS = 8.0F, FLOAT_TOP_U = 4.5F, FLOAT_TOP_V = 1.0F;
    /** A plain pale texture to colour the line with. */
    private static final Identifier PLAIN = Identifier.withDefaultNamespace("textures/block/white_concrete.png");
    private static final int LINE_COLOUR = 0xFFB9B9B9;
    /** The line's length and thickness and the float's size, in the rod sprite's own pixels. */
    private static final float LINE_PX = 6.0F, THICK_PX = 0.35F, FLOAT_PX = 6.0F;
    /** Bait and bead size for a float one block wide (the same proportions as on a cast bobber). */
    private static final float BAIT_SCALE = 0.7F, BEAD_SCALE = 0.6F;
    /** Pieces the line is drawn in, and how far it bows out (share of its length) when it's slack. */
    private static final int PIECES = 3;
    private static final float BOW = 0.35F;

    /** Pull down (blocks/s2), air drag (1/s), and the farthest it swings from straight down (degrees). */
    private static final double GRAVITY = 12.0D, AIR = 0.35D;
    /** How much of the holder's falling and landing goes into the swing (the rest is the hop): they fall faster than the float. */
    private static final double FALL_SHARE = 0.3D;
    private static final double SWING_MOST = 70.0D;
    /** By the rod's drag, loosest to tightest: how much of the holder's movement it feels, and how fast it settles (1/s). */
    private static final double[] FEEL = {1.0D, 0.9D, 0.8D, 0.55D, 0.3D}, SETTLE = {1.2D, 1.7D, 2.3D, 3.8D, 6.5D};
    /** The float's hop as the line goes slack (a jump, a landing): its spring, damping, and how far it can go (share of the line). */
    private static final double HOP_SPRING = 90.0D, HOP_DAMP = 6.5D, HOP_MOST = 0.5D, HOP_LEAST = -0.04D;
    /** Seconds the tip's speed is smoothed over (uneven frames), the longest step, and the most speed change felt in one frame. */
    private static final double SMOOTH = 0.04D, STEP = 1.0D / 120.0D, JOLT_MOST = 12.0D;
    /** Not drawn for this long (s), or the tip this far off at once (blocks), and it starts again at rest. */
    private static final double STALE = 0.25D, JUMPED = 3.0D;
    /** Past this far from the camera (blocks) a line just hangs; and the most that swing at once. */
    private static final float SWING_RANGE = 24.0F;
    private static final int SWINGS_MOST = 24;
    /** A tip farther than this (blocks, times the holder's scale) from its holder isn't being drawn in the world. */
    private static final double MAX_REACH = 4.0D;

    /** Rod hands whose line is in, by the item state that draws them. */
    private static final Map<ItemStackRenderState, Held> HELD = new WeakHashMap<>();
    private static final Map<Integer, Swing> SWINGS = new HashMap<>();
    /** Others' lines that are out but aren't the game's fishing hook (Kingdoms' anglers): their rods hang nothing. */
    private static final List<Predicate<LivingEntity>> LINE_OUT = new ArrayList<>();

    private static @Nullable Held drawing;
    private static boolean caught;
    private static final Vector3f TIP = new Vector3f();
    private static float scale;
    /** Down in the entity preview being drawn on a screen (the inventory), else null. */
    private static @Nullable Vector3f previewDown;

    /** One rod hand. */
    private static final class Held {
        int key;
        boolean firstPerson;
        int drag;
        /** Third person: the holder's drawn body. */
        @Nullable ArmedEntityRenderState body;
        final ItemStackRenderState bait = new ItemStackRenderState(), bead = new ItemStackRenderState();
    }

    /** One swinging line: the float from the tip, how it moves against the tip, and the tip's own movement. */
    private static final class Swing {
        double tipX, tipY, tipZ, tipVx, tipVy, tipVz;
        double x, y = -1.0D, z, vx, vy, vz;
        double hop, hopSpeed;
        long at;
    }

    private RodSwing() {
    }

    /** Rods held by whoever {@code out} is true for have their line out: they hang nothing. */
    public static void lineOut(Predicate<LivingEntity> out) {
        LINE_OUT.add(out);
    }

    /** Third person: {@code entity}'s held items were just put in {@code state}. */
    public static void armed(LivingEntity entity, ArmedEntityRenderState state) {
        mark(entity, state, true);
        mark(entity, state, false);
    }

    private static void mark(LivingEntity entity, ArmedEntityRenderState state, boolean right) {
        ItemStackRenderState item = right ? state.rightHandItemState : state.leftHandItemState;
        ItemStack stack = right ? state.rightHandItemStack : state.leftHandItemStack;
        Held held = mark(entity, item, stack, right ? HumanoidArm.RIGHT : HumanoidArm.LEFT, false);
        if (held != null) {
            held.body = state;
        }
    }

    /** First person: your hands are about to be drawn. */
    public static void hands(FirstPersonHandsAndItemsRenderState state) {
        Player player = Minecraft.getInstance().player;
        if (player != null) {
            mark(player, state.mainHandRenderState, state.mainHandItem, player.getMainArm(), true);
            mark(player, state.offHandRenderState, state.offHandItem, player.getMainArm().getOpposite(), true);
        }
    }

    private static @Nullable Held mark(LivingEntity entity, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, boolean firstPerson) {
        if (!hangs(entity, stack, arm)) {
            HELD.remove(item);
            return null;
        }
        Held held = HELD.computeIfAbsent(item, i -> new Held());
        held.key = entity.getId() << 2 | (firstPerson ? 2 : 0) | (arm == HumanoidArm.RIGHT ? 1 : 0);
        held.firstPerson = firstPerson;
        held.drag = FishRun.drag(stack) - 1;
        Identifier bait = HookBait.BAIT == null ? null : stack.get(HookBait.BAIT);
        show(held.bait, bait == null ? null : BuiltInRegistries.ITEM.getOptional(bait).orElse(null), entity);
        show(held.bead, FishTackle.bead(FishTackle.fit(stack)), entity);
        return held;
    }

    private static void show(ItemStackRenderState state, @Nullable Item item, LivingEntity entity) {
        if (item == null) {
            state.clear();
        } else {
            Minecraft.getInstance().getItemModelResolver().updateForNonLiving(state, new ItemStack(item), ItemDisplayContext.GROUND, entity);
        }
    }

    /** {@code stack} is a rod with its line in: whole, drawn with its own model, and not the one {@code entity} fishes with. */
    private static boolean hangs(LivingEntity entity, ItemStack stack, HumanoidArm arm) {
        if (!HookBait.isRod(stack) || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(stack.get(DataComponents.ITEM_MODEL)) || broken(stack)) {
            return false;
        }
        if (entity instanceof Player player && player.fishing != null) {
            return RodTip.holdingArm(player) != arm;
        }
        for (Predicate<LivingEntity> out : LINE_OUT) {
            if (out.test(entity)) {
                return false;
            }
        }
        return true;
    }

    private static boolean broken(ItemStack stack) {
        return com.jaymospowers.tinkering.ToolStats.isBroken(stack);
    }

    /** {@code item} is about to be drawn. */
    public static void submitting(ItemStackRenderState item) {
        drawing = HELD.isEmpty() ? null : HELD.get(item);
        caught = false;
    }

    /** A rod with its line in is being drawn, and its tip isn't known yet. */
    public static boolean watching() {
        return drawing != null && !caught;
    }

    /** The rod's first layer is drawn with {@code pose} (display transform applied). */
    public static void layer(Matrix4fc pose, Vector3fc[] extents) {
        caught = true;
        pose.transformPosition(RodTip.modelTip(extents), TIP);
        scale = pose.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)).length();
    }

    /** An entity is about to be drawn on a screen on {@code pose}, turned by {@code turn}: its rod's line hangs still from it. */
    public static void preview(Matrix4fc pose, Quaternionfc turn) {
        previewDown = pose.transformDirection(turn.transform(new Vector3f(0.0F, -1.0F, 0.0F))).normalize();
    }

    public static void previewDone() {
        previewDown = null;
    }

    /** The item is drawn: hangs the line from its tip. */
    public static void submitted(SubmitNodeCollector collector, int light, int outline) {
        Held held = drawing;
        drawing = null;
        if (held == null || !caught || !(scale > 0.0F)) {
            return;
        }
        Vector3f down = new Vector3f(0.0F, -1.0F, 0.0F);
        float hop = 0.0F;
        if (previewDown != null) {
            down.set(previewDown);
        } else {
            CameraRenderState camera = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
            if (camera == null || camera.pos == null || !inWorld(held, camera.pos)) {
                return;
            }
            if (!LowEndMode.on() && TIP.lengthSquared() < SWING_RANGE * SWING_RANGE) {
                Swing swing = swing(held.key);
                if (swing != null) {
                    step(swing, TIP.x + camera.pos.x, TIP.y + camera.pos.y, TIP.z + camera.pos.z,
                            (LINE_PX + FLOAT_PX) / 16.0D * scale, held.drag);
                    down.set((float) swing.x, (float) swing.y, (float) swing.z);
                    hop = (float) swing.hop;
                }
            }
        }
        draw(held, collector, new Vector3f(TIP), down, hop, scale / 16.0F, light, outline);
    }

    /** Whether the rod was drawn at its holder, not on some screen of its own. */
    private static boolean inWorld(Held held, Vec3 camera) {
        if (held.firstPerson || held.body == null) {
            return true;
        }
        double x = TIP.x + camera.x - held.body.x, y = TIP.y + camera.y - held.body.y, z = TIP.z + camera.z - held.body.z;
        double reach = MAX_REACH * Math.max(1.0F, held.body.scale);
        return x * x + y * y + z * z <= reach * reach;
    }

    // ---------------------------------------------------------------- the swing

    private static @Nullable Swing swing(int key) {
        Swing swing = SWINGS.get(key);
        if (swing == null) {
            if (SWINGS.size() >= SWINGS_MOST) {
                long now = System.nanoTime();
                SWINGS.values().removeIf(old -> now - old.at > STALE * 1.0E9D);
                if (SWINGS.size() >= SWINGS_MOST) {
                    return null;
                }
            }
            swing = new Swing();
            swing.at = Long.MIN_VALUE;
            SWINGS.put(key, swing);
        }
        return swing;
    }

    private static void step(Swing s, double x, double y, double z, double length, int drag) {
        long now = System.nanoTime();
        double dt = s.at == Long.MIN_VALUE ? STALE : (now - s.at) * 1.0E-9D;
        double mx = x - s.tipX, my = y - s.tipY, mz = z - s.tipZ;
        if (dt >= STALE || mx * mx + my * my + mz * mz > JUMPED * JUMPED) {
            s.x = s.z = s.vx = s.vy = s.vz = s.tipVx = s.tipVy = s.tipVz = s.hop = s.hopSpeed = 0.0D;
            s.y = -1.0D;
            s.tipX = x;
            s.tipY = y;
            s.tipZ = z;
            s.at = now;
            return;
        }
        if (dt < 5.0E-4D) {
            return; // drawn twice in one frame (a shadow)
        }
        s.at = now;
        s.tipX = x;
        s.tipY = y;
        s.tipZ = z;
        advance(s, mx / dt, my / dt, mz / dt, dt, length, drag);
    }

    /** Moves {@code s} on by {@code dt} seconds with the tip moving at the given speed (blocks/s), on a line {@code length} long. */
    private static void advance(Swing s, double tvx, double tvy, double tvz, double dt, double length, int drag) {
        double feel = FEEL[drag], settle = SETTLE[drag];
        double follow = 1.0D - Math.exp(-dt / SMOOTH);
        double jx = (tvx - s.tipVx) * follow, jy = (tvy - s.tipVy) * follow, jz = (tvz - s.tipVz) * follow;
        s.tipVx += jx;
        s.tipVy += jy;
        s.tipVz += jz;
        double jolt = Math.sqrt(jx * jx + jy * jy + jz * jz);
        double cap = jolt > JOLT_MOST ? JOLT_MOST / jolt : 1.0D;
        int steps = Math.max(1, Mth.ceil(dt / STEP));
        double h = dt / steps, share = feel * cap / steps;
        double cos = Math.cos(Math.toRadians(SWING_MOST)), sin = Math.sin(Math.toRadians(SWING_MOST));
        for (int i = 0; i < steps; i++) {
            // the float lags behind the tip's changes of speed; it falls, settles and drags through the air
            s.vx += -jx * share - (settle * s.vx + AIR * (s.vx + feel * s.tipVx)) * h;
            s.vy += -jy * share * FALL_SHARE - (GRAVITY + settle * s.vy + AIR * s.vy) * h;
            s.vz += -jz * share - (settle * s.vz + AIR * (s.vz + feel * s.tipVz)) * h;
            double nx = s.x + s.vx * h / length, ny = s.y + s.vy * h / length, nz = s.z + s.vz * h / length;
            double n = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (n < 1.0E-6D) {
                nx = 0.0D;
                ny = -1.0D;
                nz = 0.0D;
                n = 1.0D;
            }
            s.x = nx / n;
            s.y = ny / n;
            s.z = nz / n;
            double side = Math.sqrt(s.x * s.x + s.z * s.z);
            if (-s.y < cos && side > 1.0E-6D) {
                // as far as it goes
                s.x *= sin / side;
                s.z *= sin / side;
                s.y = -cos;
                double out = (s.vx * s.x + s.vz * s.z) / sin;
                if (out > 0.0D) {
                    s.vx -= out * s.x / sin;
                    s.vz -= out * s.z / sin;
                    s.vy = 0.0D;
                }
            }
            // the line holds it: no speed along it
            double along = s.vx * s.x + s.vy * s.y + s.vz * s.z;
            s.vx -= along * s.x;
            s.vy -= along * s.y;
            s.vz -= along * s.z;
            // the tip dropping away (or stopping dead) leaves the line slack for a moment
            s.hopSpeed += -jy * share - (HOP_SPRING * s.hop + HOP_DAMP * s.hopSpeed) * h;
            s.hop += s.hopSpeed * h;
            if (s.hop < HOP_LEAST) {
                s.hop = HOP_LEAST;
                s.hopSpeed *= -0.35D;
            } else if (s.hop > HOP_MOST) {
                s.hop = HOP_MOST;
                s.hopSpeed = Math.min(0.0D, s.hopSpeed);
            }
        }
    }

    // ---------------------------------------------------------------- drawing it

    /**
     * The line from {@code tip} along {@code down} (camera-relative), the float turned to the camera at its end, the bead and
     * the bait on it. {@code px}: one of the rod's pixels, in blocks.
     */
    private static void draw(Held held, SubmitNodeCollector collector, Vector3f tip, Vector3f down, float hop, float px, int light, int outline) {
        Vector3f toCamera = previewDown != null ? new Vector3f(0.0F, 0.0F, 1.0F) : new Vector3f(tip).negate();
        // to the viewer's right, and toward them
        Vector3f across = new Vector3f(toCamera).cross(down);
        if (across.lengthSquared() < 1.0E-8F) {
            across.set(1.0F, 0.0F, 0.0F);
        }
        across.normalize();
        Vector3f front = new Vector3f(down).cross(across).normalize();
        float reach = LINE_PX * px * (1.0F - hop), bow = hop > 0.0F ? LINE_PX * px * BOW * Mth.sqrt(hop) : 0.0F, half = THICK_PX * px * 0.5F;
        Vector3f end = new Vector3f(down).mul(reach).add(tip);
        PoseStack stack = new PoseStack();
        collector.submitCustomGeometry(stack, RenderTypes.entityCutout(PLAIN), (pose, buffer) -> {
            for (int i = 0; i < PIECES; i++) {
                float a = (float) i / PIECES, b = (float) (i + 1) / PIECES;
                float sideA = bow * 4.0F * a * (1.0F - a), sideB = bow * 4.0F * b * (1.0F - b);
                corner(buffer, pose, tip, down, across, reach * a, sideA - half, 0.4F, 0.4F, LINE_COLOUR, light, front);
                corner(buffer, pose, tip, down, across, reach * b, sideB - half, 0.4F, 0.6F, LINE_COLOUR, light, front);
                corner(buffer, pose, tip, down, across, reach * b, sideB + half, 0.6F, 0.6F, LINE_COLOUR, light, front);
                corner(buffer, pose, tip, down, across, reach * a, sideA + half, 0.6F, 0.4F, LINE_COLOUR, light, front);
            }
        });
        float texel = FLOAT_PX * px / FLOAT_TEXELS;
        float left = -FLOAT_TOP_U * texel, right = (FLOAT_TEXELS - FLOAT_TOP_U) * texel;
        float top = -FLOAT_TOP_V * texel, bottom = (FLOAT_TEXELS - FLOAT_TOP_V) * texel;
        collector.submitCustomGeometry(stack, RenderTypes.entityCutout(FLOAT), (pose, buffer) -> {
            corner(buffer, pose, end, down, across, top, left, 0.0F, 0.0F, -1, light, front);
            corner(buffer, pose, end, down, across, bottom, left, 0.0F, 1.0F, -1, light, front);
            corner(buffer, pose, end, down, across, bottom, right, 1.0F, 1.0F, -1, light, front);
            corner(buffer, pose, end, down, across, top, right, 1.0F, 0.0F, -1, light, front);
        });
        if (held.bait.isEmpty() && held.bead.isEmpty()) {
            return;
        }
        // items stand up along the line, facing the camera
        Quaternionf turn = new Matrix3f(across, new Vector3f(down).negate(), front).getNormalizedRotation(new Quaternionf());
        item(held.bead, collector, stack, new Vector3f(end), turn, FLOAT_PX * px * BEAD_SCALE, light, outline);
        item(held.bait, collector, stack, new Vector3f(down).mul(bottom).add(end), turn, FLOAT_PX * px * BAIT_SCALE, light, outline);
    }

    private static void item(ItemStackRenderState item, SubmitNodeCollector collector, PoseStack stack, Vector3f at, Quaternionf turn, float size,
            int light, int outline) {
        if (item.isEmpty()) {
            return;
        }
        stack.pushPose();
        stack.translate(at.x, at.y, at.z);
        stack.rotate(turn);
        stack.scale(size, size, size);
        item.submit(stack, collector, light, OverlayTexture.NO_OVERLAY, outline);
        stack.popPose();
    }

    /** One corner, {@code along} the hanging line from {@code from} and {@code side} across it. */
    private static void corner(VertexConsumer buffer, PoseStack.Pose pose, Vector3f from, Vector3f down, Vector3f across, float along, float side,
            float u, float v, int colour, int light, Vector3f normal) {
        buffer.addVertex(pose, from.x + down.x * along + across.x * side, from.y + down.y * along + across.y * side,
                from.z + down.z * along + across.z * side)
            .setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, normal.x, normal.y, normal.z);
    }
}
