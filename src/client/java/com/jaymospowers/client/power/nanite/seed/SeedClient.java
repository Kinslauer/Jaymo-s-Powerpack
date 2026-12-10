package com.jaymospowers.client.power.nanite.seed;

import com.jaymospowers.power.nanite.Txt;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import java.util.ArrayDeque;
import com.jaymospowers.client.power.nanite.NanoInput;
import com.jaymospowers.power.nanite.seed.NaniteMass;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedRules;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Your own game's side of Seed Nanites: where the seeded things are around you (the world tells it), what you're
 * looking at, and the controls (see SeedRules; the control hints in the corner list them as they apply):
 * <ul>
 * <li>Looking at your own seeded blocks or water, empty-handed: right-click lifts it (crouch first if it's something
 * that opens, like a trapdoor). On water, the mouse wheel picks how much of it.</li>
 * <li>Carrying it: it floats where you look. Right-click sets it down (or pours it) against what you look at;
 * left-click throws it; crouch and left-click sends it back where it came from; the mouse wheel moves it nearer or
 * farther.</li>
 * </ul>
 */
public final class SeedClient {
	private SeedClient() {
	}

	/** Seeded spots around you, with their flags (SeedPayloads.MINE, WATER, OPEN). */
	private static final Long2ByteOpenHashMap NEAR = new Long2ByteOpenHashMap();
	/** Your own seeded spot under the crosshair (or null), whether it's water, and how much of your water it's part of. */
	private static @Nullable BlockPos target;
	private static boolean targetWater;
	private static int targetSize;
	/** How much water a lift takes (the mouse wheel). */
	private static int waterAmount = 8;
	/** Right-click is still held from the last thing it did here: held, it doesn't do the next thing too. */
	private static boolean useHeld;
	private static boolean attackHeld;

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(SeedPayloads.Near.TYPE, (payload, context) -> {
			synchronized (NEAR) {
				NEAR.clear();
				for (int i = 0; i < payload.positions().length; i++) {
					NEAR.put(payload.positions()[i], payload.flags()[i]);
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(SeedPayloads.Effect.TYPE, (payload, context) ->
			SeedLook.effect(payload.kind(), payload.pos(), payload.state()));
		// walking on your own seeded water: the water holds you up (see BlockStateSlipMixin)
		SeedRules.mineWater = (player, pos) -> player.isLocalPlayer() && isMine(pos, true);
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(NaniteMass.TYPE, NaniteMassRenderer::new);
	}

	/** Is this spot seeded (anyone's)? Its flags, or 0. */
	public static byte flags(final long pos) {
		synchronized (NEAR) {
			return NEAR.get(pos);
		}
	}

	/** A copy of the seeded spots around you (for drawing). */
	static long[] spots() {
		synchronized (NEAR) {
			return NEAR.keySet().toLongArray();
		}
	}

	static @Nullable BlockPos target() {
		return target;
	}

	/** Your own seeded spot here (water or a block)? */
	public static boolean isMine(final BlockPos pos, final boolean water) {
		final byte flags = flags(pos.asLong());
		return (flags & SeedPayloads.MINE) != 0 && ((flags & SeedPayloads.WATER) != 0) == water && (flags & SeedPayloads.OPEN) == 0;
	}

	/** Can you move seeded things right now (nanites of your own, the power on, and a free hand)? */
	private static boolean canUse(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		return player != null && NanoInput.worldHasMod() && SeedRules.canControl(player) && minecraft.gui.screen() == null && !player.isSpectator();
	}

	/** The mass you're carrying, if any. */
	static @Nullable NaniteMass carrying(final Minecraft minecraft) {
		if (minecraft.level == null || minecraft.player == null) {
			return null;
		}
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (entity instanceof NaniteMass mass && mass.ownerId() == minecraft.player.getId() && mass.mode() == NaniteMass.CARRIED) {
				return mass;
			}
		}
		return null;
	}

	/** Once a tick: what you're looking at, and whether the mouse buttons are still held. */
	public static void tick(final Minecraft minecraft) {
		target = null;
		targetSize = 0;
		if (!minecraft.options.keyUse.isDown()) {
			useHeld = false;
		}
		if (!minecraft.options.keyAttack.isDown()) {
			attackHeld = false;
		}
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || !canUse(minecraft) || !player.getMainHandItem().isEmpty()) {
			return;
		}
		// what you're looking at: a block (past leaves your head is in), or your own water in front of it. Not water when
		// you're under it: there it's the blocks around you you'd be after (and someone else's water you just look through)
		final Vec3 eye = player.getEyePosition();
		final Vec3 end = eye.add(player.getLookAngle().scale(SeedRules.REACH));
		BlockHitResult hit = SeedRules.aim(minecraft.level, player, eye, end, ClipContext.Fluid.NONE);
		if (!player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) {
			final BlockHitResult wet = SeedRules.aim(minecraft.level, player, eye, end, ClipContext.Fluid.SOURCE_ONLY);
			if (wet.getType() == HitResult.Type.BLOCK && isMine(wet.getBlockPos(), true)
				&& (hit.getType() != HitResult.Type.BLOCK || wet.getLocation().distanceToSqr(eye) <= hit.getLocation().distanceToSqr(eye) + 1.0E-6)) {
				hit = wet;
			}
		}
		if (hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		final BlockPos pos = hit.getBlockPos();
		final byte flags = flags(pos.asLong());
		if ((flags & SeedPayloads.MINE) == 0 || (flags & SeedPayloads.OPEN) != 0) {
			return;
		}
		target = pos.immutable();
		targetWater = (flags & SeedPayloads.WATER) != 0;
		targetSize = joined(pos, targetWater, targetWater ? SeedRules.MOST_WATER : SeedRules.MOST_LIFTED);
	}

	/**
	 * How much a right-click would lift of what you're looking at: for water, the amount picked with the wheel (no
	 * more than there is); for blocks, all of them (up to the most at once).
	 */
	static int liftAmount() {
		if (target == null) {
			return 0;
		}
		return targetWater ? Math.max(1, Math.min(waterAmount, Math.min(SeedRules.MOST_LIFTED, targetSize))) : Math.min(SeedRules.MOST_LIFTED, targetSize);
	}

	/** How many of your own seeded spots (of the same kind) are joined to this one (up to {@code most}). */
	private static int joined(final BlockPos from, final boolean water, final int most) {
		final ArrayDeque<BlockPos> next = new ArrayDeque<>();
		final it.unimi.dsi.fastutil.longs.LongOpenHashSet seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
		next.add(from);
		seen.add(from.asLong());
		int count = 0;
		while (!next.isEmpty() && count < most) {
			final BlockPos at = next.poll();
			count++;
			for (Direction dir : Direction.values()) {
				final BlockPos to = at.relative(dir);
				if (seen.add(to.asLong()) && isMine(to, water)) {
					next.add(to);
				}
			}
		}
		return count;
	}

	// ---------------------------------------------------------------- the mouse

	/** A right-click: lift what you're looking at, or set down what you're carrying. True if it did (the game does nothing else). */
	public static boolean use(final Minecraft minecraft) {
		if (!canUse(minecraft)) {
			return false;
		}
		final NaniteMass mass = carrying(minecraft);
		if (mass != null) {
			if (!useHeld) {
				send(SeedPayloads.Act.PLACE, BlockPos.ZERO, 0);
				useHeld = true;
			}
			return true;
		}
		final LocalPlayer player = minecraft.player;
		if (target == null || player == null || !player.getMainHandItem().isEmpty()) {
			// (still holding right-click from lifting something: nothing else happens until it's let go)
			return useHeld;
		}
		// something that opens (a trapdoor, a lever) close enough to use still gets used, unless you're crouching
		if (!player.isShiftKeyDown() && opens(minecraft, target) && player.isWithinBlockInteractionRange(target, 0.0)) {
			return false;
		}
		if (!useHeld) {
			send(SeedPayloads.Act.LIFT, target, liftAmount());
			useHeld = true;
		}
		return true;
	}

	/** A left-click while carrying: throw it (crouching: send it back). True if it did. */
	public static boolean attack(final Minecraft minecraft) {
		if (!canUse(minecraft) || carrying(minecraft) == null) {
			return false;
		}
		if (!attackHeld) {
			// (the crouch key itself: pressed together with the click, you haven't crouched yet this very moment)
			final boolean crouch = minecraft.player.isShiftKeyDown() || minecraft.options.keyShift.isDown();
			send(crouch ? SeedPayloads.Act.BACK : SeedPayloads.Act.THROW, BlockPos.ZERO, 0);
			attackHeld = true;
		}
		return true;
	}

	/** The mouse wheel: nearer or farther while carrying, how much water while looking at yours. True if it was used here. */
	public static boolean scroll(final Minecraft minecraft, final double amount) {
		if (amount == 0.0 || !canUse(minecraft)) {
			return false;
		}
		if (carrying(minecraft) != null) {
			send(amount > 0 ? SeedPayloads.Act.FARTHER : SeedPayloads.Act.NEARER, BlockPos.ZERO, 0);
			return true;
		}
		if (target != null && targetWater) {
			// (from what it shows: picked more than this pond has, the next turn down starts from all of it)
			final int most = Math.min(SeedRules.MOST_LIFTED, targetSize);
			final int now = liftAmount();
			final int step = now >= 16 ? 4 : 1;
			waterAmount = Math.max(1, Math.min(most, now + (amount > 0 ? step : -step)));
			return true;
		}
		return false;
	}

	/** Left-click still held from throwing (or sending back) what you carried. */
	public static boolean attackHeld() {
		return attackHeld;
	}

	/** Does right-clicking this block do something of its own (open it, flip it)? */
	private static boolean opens(final Minecraft minecraft, final BlockPos pos) {
		final BlockState state = minecraft.level.getBlockState(pos);
		return OPENS.computeIfAbsent(state.getBlock().getClass(), SeedClient::overridesUse);
	}

	private static final java.util.Map<Class<?>, Boolean> OPENS = new java.util.concurrent.ConcurrentHashMap<>();

	private static boolean overridesUse(final Class<?> type) {
		for (Class<?> c = type; c != null && c != net.minecraft.world.level.block.state.BlockBehaviour.class; c = c.getSuperclass()) {
			for (java.lang.reflect.Method method : c.getDeclaredMethods()) {
				if (method.getName().equals("useWithoutItem") || method.getName().equals("useItemOn")) {
					return true;
				}
			}
		}
		return false;
	}

	private static void send(final int action, final BlockPos pos, final int amount) {
		ClientPlayNetworking.send(new SeedPayloads.Act(action, pos, amount));
	}

	// ---------------------------------------------------------------- what the keys do (shown with the other control hints)

	/** A heading and its lines (what to press, what it does) for the control hints in the corner. */
	public record Hint(String title, java.util.List<String[]> lines) {
	}

	/** What your keys do with nanite-ed things right now (carrying one, or looking at your own), or null. */
	public static @Nullable Hint hint(final Minecraft minecraft) {
		if (minecraft.player == null || !canUse(minecraft)) {
			return null;
		}
		final String use = minecraft.options.keyUse.getTranslatedKeyMessage().getString();
		final String attack = minecraft.options.keyAttack.getTranslatedKeyMessage().getString();
		final String crouch = minecraft.options.keyShift.getTranslatedKeyMessage().getString();
		final java.util.List<String[]> lines = new java.util.ArrayList<>();
		final NaniteMass mass = carrying(minecraft);
		if (mass != null) {
			final int count = mass.blocks().count();
			final boolean water = mass.blocks().water();
			lines.add(new String[] {use, water ? Txt.s("hint.seed.pour", "pour it where you look") : Txt.s("hint.seed.set_down", "set it down where you look")});
			lines.add(new String[] {attack, Txt.s("hint.seed.throw", "throw it")});
			lines.add(new String[] {crouch + " + " + attack, Txt.s("hint.seed.send_back", "send it back")});
			lines.add(new String[] {Txt.s("hint.seed.mouse_wheel", "Mouse wheel"), Txt.s("hint.seed.nearer_farther", "nearer / farther")});
			return new Hint(water ? (count == 1 ? Txt.s("hint.seed.carrying_water_one", "Carrying 1 block of water")
				: Txt.s("hint.seed.carrying_water", "Carrying %s blocks of water", count))
				: (count == 1 ? Txt.s("hint.seed.carrying_one", "Carrying 1 block") : Txt.s("hint.seed.carrying", "Carrying %s blocks", count)), lines);
		}
		if (target == null) {
			return null;
		}
		if (targetWater) {
			lines.add(new String[] {use, Txt.s("hint.seed.lift_water", "lift %s of %s blocks", liftAmount(), Math.min(SeedRules.MOST_LIFTED, targetSize))});
			lines.add(new String[] {Txt.s("hint.seed.mouse_wheel", "Mouse wheel"), Txt.s("hint.seed.more_less", "more / less")});
			return new Hint(Txt.s("hint.seed.your_water", "Your nanite water"), lines);
		}
		final boolean opens = opens(minecraft, target) && minecraft.player.isWithinBlockInteractionRange(target, 0.0);
		final String what = targetSize >= SeedRules.MOST_LIFTED ? Txt.s("hint.seed.lift_nearest", "lift the nearest %s", SeedRules.MOST_LIFTED)
			: targetSize == 1 ? Txt.s("hint.seed.lift_it", "lift it") : Txt.s("hint.seed.lift_them", "lift them");
		lines.add(new String[] {opens ? crouch + " + " + use : use, what});
		return new Hint(targetSize == 1 ? Txt.s("hint.seed.your_block", "Your nanite block") : Txt.s("hint.seed.your_blocks", "Your nanite blocks"), lines);
	}

	/** Gone with the world. */
	public static void clear() {
		synchronized (NEAR) {
			NEAR.clear();
		}
		target = null;
	}
}
