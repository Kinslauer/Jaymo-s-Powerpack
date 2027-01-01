package com.jaymospowers.core.finisher;

import com.jaymospowers.core.Powers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.AmbushScenes;
import com.jaymospowers.core.finisher.scene.Spots;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.wounds.DroppedArms;
import com.jaymospowers.core.wounds.Knockout;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.power.web.WebHanging;
import com.jaymospowers.power.web.WebParkour;
import com.jaymospowers.power.web.WebPower;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Takedowns the spot makes (Andy's picks, 2027-01-01), with the clicks the rest already use: Shift and the left button held
 * kills, the right leaves them out cold. On someone who hasn't seen you: from a perch over them, off a wall or a ceiling you
 * cling to, at an edge, from under a hatch (a web slinger's, bare-handed), or from behind something low (anyone's). And on
 * one whose guard is broken, bare-handed: their own weapon torn out of their hand, which you keep.
 * <p>
 * {@link #plan} says which there is here, on either side: the client asks it for the click and the hint, and the server asks
 * again before anything happens. No room for one, and whatever the click did before goes ahead. Acted out in
 * {@link AmbushScenes} on stages {@link Spots} lays; none is ever named on screen.
 */
public final class Ambushes {
	/** How often a beaten foe's weapon is torn off them, when it could be and something else would do as well. */
	static final float WRENCH_SHARE = 0.55F, WRENCH_SHARE_WEB = 0.4F;
	/** How long a hatch stands open (ticks), and how long after that it waits for whoever's in it. */
	static final int HATCH_OPEN = 34, HATCH_WAIT = 100;
	/** How far round you someone not in your sights is looked for: on the hatch over you, past your cover (blocks). */
	static final double NEAR = 4.5;

	/** What can be done to someone from here: the move, its stage, and the hatch it goes through. */
	public record Plan(Kind kind, Stage stage, @Nullable BlockPos hatch) {
	}

	/** A hatch that's been opened, and what goes back there. */
	private record Opened(ServerLevel level, BlockPos pos, BlockState was, long until) {
	}

	private static final List<Opened> OPENED = new ArrayList<>();
	/** The hatch each move under way goes through, and a weapon on its way between two hands. */
	private static final Map<UUID, BlockPos> HATCHES = new HashMap<>();
	private static final Map<UUID, ItemEntity> SNATCHED = new HashMap<>();

	private Ambushes() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Ambushes::hatches);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			// (before the world is saved: nobody finds a hole where a grate was)
			OPENED.forEach(Ambushes::shut);
			OPENED.clear();
			HATCHES.clear();
			SNATCHED.clear();
		});
	}

	// ---- what there is to do here ------------------------------------------------------------------------------------------

	/** Whether {@code player} could do one to {@code body} just now. Either side. */
	public static boolean offers(Player player, LivingEntity body, boolean spare) {
		return plan(player, body, spare) != null;
	}

	/** The move this spot makes of {@code body}, or null. Either side; looks at blocks only once everything cheaper has passed. */
	static @Nullable Plan plan(Player player, LivingEntity body, boolean spare) {
		if (!(body instanceof Mob mob) || player.isSpectator() || player.isPassenger() || player.isInWater() || spare && !Knockout.chokeable(mob)) {
			return null;
		}
		Plan wild = Wilds.plan(player, mob, spare);
		if (wild != null) {
			return wild;
		}
		if (Opening.broken(body)) {
			return wrench(player, mob, spare);
		}
		if (!Finishers.quarry(player, body) || !WebFinishers.fits(body) || !Finishers.unaware(player, body) || !spare && Finishers.swornFaceToFace(player)) {
			return null;
		}
		Plan web = WebFinishers.applies(player) ? webbed(player, mob, spare) : null;
		return web != null || !player.isShiftKeyDown() ? web : of(Kind.A_COVER, Spots.cover(player, body, spare));
	}

	private static @Nullable Plan webbed(Player player, Mob body, boolean spare) {
		Direction side = WebParkour.clungTo(player);
		if (side == Direction.UP) {
			return of(Kind.A_CEILING, Spots.ceiling(player, body, spare));
		}
		if (side != null) {
			return of(Kind.A_STICK_WALL, Spots.stickWall(player, body, side, spare));
		}
		if (body.getY() - player.getY() > 1.0) {
			BlockPos hatch = Spots.hatch(player);
			if (hatch == null) {
				return null;
			}
			Kind kind = player.onClimbable() ? Kind.A_SHAFT : Kind.A_HATCH;
			Stage stage = kind == Kind.A_SHAFT ? Spots.shaft(player, body, hatch, spare) : Spots.hatch(player, body, hatch, spare);
			return stage == null ? null : new Plan(kind, stage, hatch);
		}
		if (!player.onGround()) {
			return null;
		}
		if (player.getY() - body.getY() > 1.0) {
			Plan stuck = of(Kind.A_STICK, Spots.stick(player, body, spare));
			return stuck != null ? stuck : of(Kind.A_ZIP_KICK, Spots.zip(player, body, spare));
		}
		return player.isWithinEntityInteractionRange(body, Finishers.SLACK) && Finishers.fromBehind(player, body) ? of(Kind.A_EDGE, Spots.edge(player, body, spare)) : null;
	}

	/** Their weapon in your empty hand: within reach, or for a web slinger from further off, on a line. */
	private static @Nullable Plan wrench(Player player, Mob body, boolean spare) {
		if (!FightModules.EXECUTIONS || !player.getMainHandItem().isEmpty() || !player.onGround() || !DroppedArms.weapon(body.getMainHandItem())
			|| !WebFinishers.fits(body) || Finishers.helpless(body) || !Finishers.finishable(player, body) || !spare && !Finishers.mayKill(player, body)) {
			return null;
		}
		if (player.isWithinEntityInteractionRange(body, Finishers.SLACK)) {
			return of(Kind.A_WRENCH, Stage.lay(player, body, AmbushScenes.of("A_WRENCH"), spare));
		}
		return WebFinishers.applies(player) ? of(Kind.A_WRENCH_LINE, Spots.line(player, body, spare)) : null;
	}

	private static @Nullable Plan of(Kind kind, @Nullable Stage stage) {
		return stage == null ? null : new Plan(kind, stage, null);
	}

	/** Someone to do one to whom you can't be looking at: stood on the hatch over you, or walking by the other side of your cover. Either side. */
	public static @Nullable LivingEntity unseenBy(Player player) {
		return player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(NEAR), e -> offers(player, e, false) || offers(player, e, true)).stream()
			.min(Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
	}

	// ---- doing it ----------------------------------------------------------------------------------------------------------

	/** {@code player}'s press on {@code body}: one begun if the spot makes one. False, and nothing has happened, if not. */
	static boolean begin(ServerLevel level, ServerPlayer player, LivingEntity body, boolean spare) {
		Plan plan = plan(player, body, spare);
		if (plan == null || plan.kind() == Kind.A_WRENCH
			&& level.getRandom().nextFloat() >= (WebFinishers.applies(player) ? WRENCH_SHARE_WEB : WRENCH_SHARE)) {
			return false;
		}
		if (!spare && !Finishers.vowsAllow(player, body)) {
			return true;
		}
		if (plan.hatch() != null) {
			HATCHES.put(player.getUUID(), plan.hatch());
		}
		if (plan.kind().wild()) {
			Wilds.begins(player, (Mob) body);
		}
		if (!plan.kind().unseen()) {
			Opening.hold(body, plan.kind().length + 10);
		}
		Finishers.beginScene(level, player, body, plan.kind(), plan.stage());
		return true;
	}

	/** One tick of it, {@code t}: the hatch under them, the weapon out of their hand. */
	static void tick(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int t) {
		if (t == AmbushScenes.HATCH_OPENS && (kind == Kind.A_HATCH || kind == Kind.A_SHAFT)) {
			BlockPos hatch = HATCHES.remove(player.getUUID());
			if (hatch != null) {
				open(level, hatch);
			}
		}
		if (kind == Kind.A_WRENCH && t == AmbushScenes.WRENCHED) {
			take(level, player, torn(level, body));
		}
		if (kind == Kind.A_WRENCH_LINE) {
			snatch(level, player, body, t);
		}
	}

	/** Out of their hand: what they held, or nothing. */
	private static ItemStack torn(ServerLevel level, LivingEntity body) {
		ItemStack held = body.getMainHandItem();
		if (!DroppedArms.weapon(held) || com.jaymospowers.core.within.WithinShadow.disarmed(body)) {
			return ItemStack.EMPTY;
		}
		body.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		level.playSound(null, body.getX(), body.getEyeY(), body.getZ(), SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.PLAYERS, 1.0F, 0.7F);
		level.playSound(null, body.getX(), body.getEyeY(), body.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 1.0F, 0.8F);
		return held;
	}

	/** Into your empty hand, yours to keep; the hand full by now, into your pack or at your feet. */
	private static void take(ServerLevel level, ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		level.playSound(null, player.getX(), player.getY(0.6), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.9F, 1.1F);
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		} else {
			player.handleExtraItemsCreatedOnUse(stack);
		}
	}

	/** The weapon on the end of the line: out of their hand, across, and into yours. */
	private static void snatch(ServerLevel level, ServerPlayer player, LivingEntity body, int t) {
		UUID id = player.getUUID();
		if (t == AmbushScenes.SNATCHED) {
			ItemStack stack = torn(level, body);
			if (!stack.isEmpty()) {
				ItemEntity item = new ItemEntity(level, body.getX(), body.getY(0.6), body.getZ(), stack);
				item.setNoGravity(true);
				item.setNeverPickUp();
				item.setDeltaMovement(player.position().add(0.0, 1.1, 0.0).subtract(item.position()).scale(1.0 / (AmbushScenes.WRENCHED - AmbushScenes.SNATCHED)));
				level.addFreshEntity(item);
				SNATCHED.put(id, item);
			}
		} else if (t == AmbushScenes.WRENCHED) {
			caught(level, player);
		}
	}

	/** A weapon still on its way is in {@code player}'s hand now. */
	private static void caught(ServerLevel level, ServerPlayer player) {
		ItemEntity item = SNATCHED.remove(player.getUUID());
		if (item != null && !item.isRemoved()) {
			ItemStack stack = item.getItem().copy();
			item.discard();
			take(level, player, stack);
		}
	}

	/**
	 * The last of it, for one left off the ground: stuck to the wall or hung from the ceiling, alive and {@code cold} or what's
	 * left of them. True if that's all there is to do to them (they're not to fall limp).
	 */
	static boolean left(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, boolean cold) {
		var scene = Stage.scene(kind);
		Stage stage = Stage.of(player);
		if (scene == null || !scene.held || stage == null) {
			return false;
		}
		Vec3 at = stage.landing(scene);
		boolean ceiling = kind == Kind.A_CEILING;
		Vec3 anchor = ceiling ? new Vec3(at.x, stage.y() + stage.lift(), at.z) : at.add(stage.at(-Stage.OFF_WALL, AmbushScenes.UNDER, 0.0).subtract(stage.at(0.0, 0.0, 0.0)));
		Vec3 in = ceiling ? new Vec3(0.0, 0.3, 0.0) : stage.at(-0.3, -0.3, 0.0).subtract(stage.at(0.0, 0.0, 0.0));
		BlockPos block = BlockPos.containing(anchor.add(in));
		Direction face = ceiling ? Direction.DOWN : Direction.fromYRot(stage.yaw());
		if (!cold) {
			WebHanging.hangBody(level, player, body, anchor, block, face);
		} else if (ceiling) {
			WebHanging.hang(level, player, body, anchor, block);
		} else {
			WebHanging.stick(level, body, at, stage.yaw(), WebHanging.STUCK_TICKS);
		}
		return cold;
	}

	/** It's over, played out or called off. */
	static void ended(ServerPlayer player, LivingEntity body) {
		HATCHES.remove(player.getUUID());
		if (player.level() instanceof ServerLevel level) {
			caught(level, player);
		}
		if (body.isNoGravity() && !WebHanging.webbedUp(body) && !(body instanceof Mob mob && mob.isNoAi())) {
			body.setNoGravity(false);
		}
	}

	// ---- hatches -----------------------------------------------------------------------------------------------------------

	private static void open(ServerLevel level, BlockPos pos) {
		BlockState was = level.getBlockState(pos);
		if (was.getBlock() instanceof TrapDoorBlock) {
			level.setBlock(pos, was.setValue(TrapDoorBlock.OPEN, true), Block.UPDATE_CLIENTS);
			level.playSound(null, pos, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.6F, 0.8F);
		} else if (was.is(Spots.PULLED_THROUGH)) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			level.playSound(null, pos, SoundEvents.COPPER_GRATE_HIT, SoundSource.BLOCKS, 0.7F, 0.6F);
		} else {
			return;
		}
		OPENED.add(new Opened(level, pos, was, level.getGameTime() + HATCH_OPEN));
	}

	private static void hatches(MinecraftServer server) {
		if (!OPENED.isEmpty()) {
			OPENED.removeIf(o -> {
				long over = o.level().getGameTime() - o.until();
				if (over < 0 || over < HATCH_WAIT && !o.level().getEntitiesOfClass(LivingEntity.class, new AABB(o.pos())).isEmpty()) {
					return false;
				}
				shut(o);
				return true;
			});
		}
	}

	/** As it was, if nobody's put anything else there. */
	private static void shut(Opened o) {
		BlockState now = o.level().getBlockState(o.pos());
		boolean door = o.was().getBlock() instanceof TrapDoorBlock;
		if (door ? now == o.was().setValue(TrapDoorBlock.OPEN, true) : now.isAir()) {
			o.level().setBlock(o.pos(), o.was(), Block.UPDATE_CLIENTS);
			o.level().playSound(null, o.pos(), door ? SoundEvents.WOODEN_TRAPDOOR_CLOSE : SoundEvents.COPPER_GRATE_PLACE, SoundSource.BLOCKS, 0.5F, 0.8F);
		}
	}
}
