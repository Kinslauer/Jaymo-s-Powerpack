package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Tempo;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Keeper's trial as scenes (Z Fighter beat sheet L2 to L6), round {@link ZFighterLookoutBoss}'s set fight:
 * <ul>
 * <li><b>L2, the door opens</b> ({@link #doorOpens}): the Chamber door's light spills out over the courtyard, his shadow
 * slides out along it, then he steps through, and everyone on the Lookout gets the arrival shot. The Keeper doesn't help,
 * but each time a fighter goes down he winces ({@link #wince}: he flinches, head down).</li>
 * <li><b>L3, the great wave</b> ({@link #tilesRise}): as he gathers it, pieces shaped like the Lookout's tiles lift round
 * him, hang while the wave goes, and settle back as he slumps (block displays; the real floor is never touched). The
 * screen hums. The clash itself is the beam struggle that was already there, friends' ki and all.</li>
 * <li><b>L4, his back</b> ({@link #again}): spent, no line: his breath heavy, his ki sinking off him, the mark on his
 * back. Strike it and he turns his head slowly to you: "Again."</li>
 * <li><b>L5, pulled through the door</b> ({@link #pulled}): the Keeper's arm, the door, a blur of white, and you're in
 * the Chamber, the fight faint behind its door. Use the door again while it's on and you watch from the Lookout's doorway
 * ({@link #watch}): held there, out of it (no blow lands on you or from you), and you can shout to a friend you look at,
 * one shout every {@link #SHOUT_EVERY} ticks (Sneak held {@link #LEAVE_HELD} ticks takes you back in): Sneak is a calm shout (they're steadied, a short guard: Resistance), a
 * swing is a fierce one (their next blow lands as a riposte, {@link Tempo#riposteReady}).</li>
 * <li><b>L6, the trial won</b>: he bows to whoever hurt him most and goes back slowly (in {@link ZFighterLookoutBoss}), the
 * Keeper names that fighter aloud ({@link #named}), and a tally is cut in the Chamber's wall ({@link #tally}), which you
 * see the next time you go in ({@link #arrived}).</li>
 * </ul>
 */
public final class ZFighterTrialBeats {
	/** L2: how long the light spills before he steps out, when his shadow starts, and how far the light runs. */
	static final int SPILL_TICKS = 40, SHADOW_AT = 18;
	static final double SPILL_FAR = 12.0;
	static final int DOOR_LIGHT = 0xFFF4D8, SHADOW = 0x120E1A;
	/** How long the Keeper winces. */
	static final int WINCE_TICKS = 24;
	/** L3: the tiles: how many, how far out from him, how high they lift at most, and how long they settle. */
	static final int TILES = 14, SETTLE_TICKS = 30;
	static final double TILE_NEAR = 1.6, TILE_FAR = 6.0, TILE_RISE = 2.8;
	/** L4: the beat before "Again." */
	static final int AGAIN_AFTER = 14;
	/** L5: the beats of being pulled through (ticks after going down past your revives). */
	static final int TO_DOOR = 18, TO_WHITE = 32, THROUGH = 38, WHITE_TICKS = 34;
	/** L5: how often the fight is heard in the Chamber, how far you may stray from the doorway, and the shouts. */
	static final int HEARD_EVERY = 30, SHOUT_EVERY = 60, SHOUT_TICKS = 100;
	static final double DOORWAY = 1.0, SHOUT_LOOK = 0.94;
	/** Sneak held this long while watching and you go back into the Chamber. */
	static final int LEAVE_HELD = 60;
	static final int SHOUT_LINES = 3;
	/** L6: the tally wall in the Chamber (south of where you come in): its row, width and height. */
	static final int TALLY_Z = 7, TALLY_HALF = 4, TALLY_ROWS = 4;

	/** How many trials have been won (on the overworld). */
	public static final AttachmentType<Integer> TALLIES = AttachmentRegistry.create(JaymosPowers.id("zfighter_trial_tallies"),
		builder -> builder.persistent(Codec.INT));

	private record Opening(ServerLevel level, Vec3 door, Vec3 out, long start, Runnable then) {
	}

	private record Tile(Display.BlockDisplay display, Vec3 base, double rise, double phase) {
	}

	private static @Nullable Opening opening;
	private static final List<Tile> TILES_UP = new ArrayList<>();
	private static long tilesFrom = -1L;
	private static int tilesRising, tilesHang;
	private static final Map<LivingEntity, Integer> WINCING = new HashMap<>();
	private static final Set<UUID> WATCHERS = new HashSet<>();
	private static final Map<UUID, Boolean> SNEAKING = new HashMap<>();
	private static final Map<UUID, Integer> SNEAK_HELD = new HashMap<>();
	private static final Map<UUID, Long> SHOUTED = new HashMap<>();

	private ZFighterTrialBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterTrialBeats::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			opening = null;
			clearTiles();
			WINCING.clear();
			WATCHERS.clear();
			SNEAKING.clear();
			SNEAK_HELD.clear();
			SHOUTED.clear();
		});
		// one watching from the doorway is out of the fight both ways
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer p && watching(p)) && !(source.getEntity() instanceof ServerPlayer p2 && watching(p2)));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
			player instanceof ServerPlayer p && watching(p) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	// ---- L2: the door opens --------------------------------------------------------------------------------------------

	/** The door's light spills out toward {@code out}, his shadow comes after it, and then {@code then} (he steps out). */
	static void doorOpens(ServerLevel level, Vec3 door, Vec3 out, Runnable then) {
		opening = new Opening(level, door, out, level.getGameTime(), then);
		MagicFx.wave(level, door.add(0.0, 0.1, 0.0), out, SPILL_FAR, 6.0F, DOOR_LIGHT, SPILL_TICKS + 20);
		level.playSound(null, door.x, door.y, door.z, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.5F, 0.7F);
	}

	private static void opening(Opening o) {
		long t = o.level.getGameTime() - o.start;
		if (t % 2 == 0) {
			// the light on the floor, reaching further out
			double reach = SPILL_FAR * Math.min(1.0, t / (double)SPILL_TICKS);
			for (int i = 0; i < 6; i++) {
				double along = o.level.getRandom().nextDouble() * reach, across = (o.level.getRandom().nextDouble() - 0.5) * (1.0 + along * 0.5);
				Vec3 side = new Vec3(-o.out.z, 0.0, o.out.x);
				Vec3 p = o.door.add(o.out.scale(along)).add(side.scale(across));
				o.level.sendParticles(MagicFx.LIGHT, p.x, p.y + 0.05, p.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
		if (t >= SHADOW_AT && t % 3 == 0) {
			// his shadow, long, sliding out ahead of him
			double length = 1.0 + (t - SHADOW_AT) * 0.35;
			for (double d = 0.5; d < length; d += 1.0) {
				MagicFx.pool(o.level, o.door.add(o.out.scale(d)).add(0.0, 0.02, 0.0), 0.55F, SHADOW, 5);
			}
		}
		if (t >= SPILL_TICKS) {
			opening = null;
			o.then.run();
		}
	}

	/** A fighter went down: the Keeper, near {@code at}, winces. */
	static void wince(ServerLevel level, Vec3 at) {
		LivingEntity keeper = ZFighterChamberWorn.keeper(level, at, 64.0);
		if (keeper == null) {
			return;
		}
		WINCING.put(keeper, WINCE_TICKS);
		level.playSound(null, keeper.getX(), keeper.getY(), keeper.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.NEUTRAL, 0.6F, 1.3F);
	}

	// ---- L3: the tiles lift ------------------------------------------------------------------------------------------

	/** He gathers the wave: tiles lift round {@code boss} over {@code rise} ticks, and hang {@code hang} more. */
	static void tilesRise(ServerLevel level, LivingEntity boss, int rise, int hang) {
		clearTiles();
		tilesFrom = level.getGameTime();
		tilesRising = rise;
		tilesHang = hang;
		var random = level.getRandom();
		for (int i = 0; i < TILES; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = TILE_NEAR + random.nextDouble() * (TILE_FAR - TILE_NEAR);
			int x = Mth.floor(boss.getX() + Math.cos(a) * d), z = Mth.floor(boss.getZ() + Math.sin(a) * d);
			BlockPos top = null;
			for (int y = Mth.floor(boss.getY()) + 1; y >= Mth.floor(boss.getY()) - 10; y--) {
				BlockPos at = new BlockPos(x, y, z);
				if (!level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()) {
					top = at;
					break;
				}
			}
			if (top == null) {
				continue;
			}
			BlockState state = level.getBlockState(top);
			if (!state.isSolid()) {
				continue;
			}
			Display.BlockDisplay tile = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
			CompoundTag tag = new CompoundTag();
			tag.putInt("teleport_duration", 3);
			tile.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
			tile.setBlockState(state);
			Quaternionf tilt = new Quaternionf().rotateX((random.nextFloat() - 0.5F) * 0.5F).rotateZ((random.nextFloat() - 0.5F) * 0.5F);
			tile.setTransformation(new Transformation(new Vector3f(-0.45F, 0.0F, -0.45F), tilt, new Vector3f(0.9F, 0.22F, 0.9F), null));
			Vec3 base = new Vec3(top.getX() + 0.5, top.getY() + 0.8, top.getZ() + 0.5);
			tile.snapTo(base.x, base.y, base.z, 0.0F, 0.0F);
			level.addFreshEntity(tile);
			TILES_UP.add(new Tile(tile, base, TILE_RISE * (0.4 + 0.6 * random.nextDouble()), random.nextDouble() * Math.PI * 2.0));
		}
	}

	private static void tiles(MinecraftServer server) {
		if (TILES_UP.isEmpty()) {
			return;
		}
		long t = server.overworld().getGameTime() - tilesFrom;
		int rise = Math.max(1, tilesRising);
		if (t > rise + tilesHang + SETTLE_TICKS) {
			clearTiles();
			return;
		}
		for (Tile tile : TILES_UP) {
			double up;
			if (t <= rise) {
				double k = t / (double)rise;
				up = tile.rise * k * k * (3.0 - 2.0 * k);
			} else if (t <= rise + tilesHang) {
				up = tile.rise + Math.sin(t * 0.15 + tile.phase) * 0.12;
			} else {
				double k = (t - rise - tilesHang) / (double)SETTLE_TICKS;
				up = tile.rise * (1.0 - k * k);
			}
			tile.display.teleportTo(tile.base.x, tile.base.y + up, tile.base.z);
		}
	}

	/** The tiles back down at once (the trial's over, or the wave is cut short). */
	static void clearTiles() {
		for (Tile tile : TILES_UP) {
			tile.display.discard();
		}
		TILES_UP.clear();
	}

	// ---- L4: "Again." ----------------------------------------------------------------------------------------------

	/** Struck on the back while spent: a beat as his head comes round, then "Again." */
	static void again(LivingEntity boss) {
		ZFighterSagaBeats.later(AGAIN_AFTER, () -> {
			if (!boss.isAlive()) {
				return;
			}
			Component line = Component.translatable("trial.jaymospowers.again");
			if (!ZFighterKingdoms.say(boss, line, ZFighterLookoutBoss.COLOR, 32.0) && boss.level() instanceof ServerLevel level) {
				for (ServerPlayer p : level.players()) {
					if (p.distanceTo(boss) <= 32.0) {
						p.sendOverlayMessage(Component.translatable("talk.jaymospowers.zfighter.says", boss.getDisplayName(), line));
					}
				}
			}
		});
	}

	// ---- L5: pulled through, and watching ------------------------------------------------------------------------------

	/** {@code player} is down past their revives: the Keeper's arm, the door at {@code door}, white, and the Chamber. */
	static void pulled(ServerLevel level, ServerPlayer player, Vec3 door) {
		LivingEntity keeper = ZFighterChamberWorn.keeper(level, player.position(), 64.0);
		if (keeper != null) {
			keeper.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			ZFighterScenes.glance(player, keeper);
		}
		ZFighterSagaBeats.later(TO_DOOR, () -> ZFighterScenes.look(player, door.add(0.0, 1.0, 0.0), TO_WHITE - TO_DOOR + 6));
		ZFighterSagaBeats.later(TO_WHITE, () -> {
			ZFighterScenes.white(player, WHITE_TICKS);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.4F);
		});
		ZFighterSagaBeats.later(THROUGH, () -> {
			if (player.isRemoved() || player.level() != level) {
				return;
			}
			Downed.getUp(level, player);
			ZFighterSites.pass(player, ZFighterSites.TIME_CHAMBER);
		});
	}

	/** Whether {@code player} watches the trial from the doorway. */
	static boolean watching(ServerPlayer player) {
		return WATCHERS.contains(player.getUUID());
	}

	/**
	 * (From the Chamber's door) One pulled out of the trial uses the door while it's on: they come out to watch from the
	 * Lookout's doorway instead of rejoining. True if so.
	 */
	static boolean watch(ServerPlayer player) {
		if (player.level().dimension() != ZFighterSites.TIME_CHAMBER || !ZFighterLookoutBoss.out(player)) {
			return false;
		}
		Vec3 spot = ZFighterLookoutBoss.doorway(player.level().getServer());
		if (spot == null) {
			return false;
		}
		WATCHERS.add(player.getUUID());
		SNEAKING.put(player.getUUID(), player.isShiftKeyDown());
		player.teleportTo(player.level().getServer().overworld(), spot.x, spot.y, spot.z, Set.of(), 0.0F, 10.0F, true);
		player.sendOverlayMessage(Component.translatable("trial.jaymospowers.watch").withStyle(ChatFormatting.GRAY));
		return true;
	}

	/** (From the swing hook) One watching swings: a fierce shout to the friend they look at. */
	public static void swung(ServerPlayer player) {
		if (watching(player)) {
			shout(player, true);
		}
	}

	private static void watchers(MinecraftServer server) {
		Iterator<UUID> it = WATCHERS.iterator();
		while (it.hasNext()) {
			UUID id = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || !ZFighterLookoutBoss.out(player) || player.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
				it.remove();
				SNEAKING.remove(id);
				SNEAK_HELD.remove(id);
				continue;
			}
			Vec3 spot = ZFighterLookoutBoss.doorway(server);
			if (spot != null && player.position().distanceTo(spot) > DOORWAY) {
				player.teleportTo(spot.x, spot.y, spot.z);
				player.setDeltaMovement(Vec3.ZERO);
				player.syncVelocity = true;
			}
			boolean sneak = player.isShiftKeyDown();
			if (sneak && !SNEAKING.getOrDefault(id, false)) {
				shout(player, false);
			}
			SNEAKING.put(id, sneak);
			int held = sneak ? SNEAK_HELD.merge(id, 1, Integer::sum) : 0;
			if (!sneak) {
				SNEAK_HELD.remove(id);
			}
			if (held >= LEAVE_HELD) {
				// back in through the door
				it.remove();
				SNEAKING.remove(id);
				SNEAK_HELD.remove(id);
				ZFighterSites.pass(player, ZFighterSites.TIME_CHAMBER);
			}
		}
	}

	/** A shout from the doorway to the fighter {@code player} looks at (or the nearest): {@code fierce} lifts, else steadies. */
	private static void shout(ServerPlayer player, boolean fierce) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = SHOUTED.get(player.getUUID());
		if (last != null && now - last < SHOUT_EVERY) {
			return;
		}
		ServerPlayer friend = null;
		double best = SHOUT_LOOK;
		ServerPlayer nearest = null;
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		for (ServerPlayer p : ZFighterLookoutBoss.fighting(level)) {
			Vec3 to = p.getBoundingBox().getCenter().subtract(eye);
			double dot = to.normalize().dot(look);
			if (dot > best) {
				best = dot;
				friend = p;
			}
			if (nearest == null || p.distanceToSqr(player) < nearest.distanceToSqr(player)) {
				nearest = p;
			}
		}
		if (friend == null) {
			friend = nearest;
		}
		if (friend == null) {
			return;
		}
		SHOUTED.put(player.getUUID(), now);
		Component line = Component.translatable("trial.jaymospowers.shout." + (fierce ? "fierce." : "calm.") + level.getRandom().nextInt(SHOUT_LINES),
			friend.getDisplayName());
		if (!ZFighterKingdoms.say(player, line, fierce ? 0xFF9050 : 0x9FE3FF, 64.0)) {
			friend.sendOverlayMessage(Component.translatable("talk.jaymospowers.zfighter.says", player.getDisplayName(), line));
		}
		if (fierce) {
			Tempo.riposteReady(friend, SHOUT_TICKS);
		} else {
			friend.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, SHOUT_TICKS, 0));
		}
		SoundEvent heard = fierce ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.AMETHYST_BLOCK_CHIME;
		level.playSound(null, friend.getX(), friend.getY(), friend.getZ(), heard, SoundSource.PLAYERS, 0.8F, fierce ? 0.7F : 1.2F);
		level.sendParticles(MagicFx.wisp(fierce ? 0xFF9050 : 0x9FE3FF, 1.0F), friend.getX(), friend.getY() + 1.0, friend.getZ(), 8, 0.3, 0.5, 0.3, 0.0);
	}

	// ---- L6: named, and the tally ----------------------------------------------------------------------------------

	/** The Keeper names the one who fought best ({@code top}) aloud. */
	static void named(ServerLevel level, LivingEntity boss, Component top) {
		LivingEntity keeper = ZFighterChamberWorn.keeper(level, boss.position(), 64.0);
		if (keeper == null) {
			return;
		}
		Component line = Component.translatable("trial.jaymospowers.keeper_top", top);
		if (!ZFighterKingdoms.say(keeper, line, 0xFFFFFF, 64.0)) {
			for (ServerPlayer p : level.players()) {
				if (p.distanceTo(keeper) <= 64.0) {
					p.sendSystemMessage(Component.translatable("talk.jaymospowers.zfighter.says", keeper.getDisplayName(), line));
				}
			}
		}
	}

	/** A trial won: one more tally in the Chamber's wall. */
	static void tally(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		overworld.setAttached(TALLIES, overworld.getAttachedOrElse(TALLIES, 0) + 1);
	}

	/** (From the door) {@code player} comes into the Chamber: the wall shows every trial won; a new tally since, they're shown it. */
	static void arrived(ServerPlayer player, ServerLevel chamber) {
		int won = chamber.getServer().overworld().getAttachedOrElse(TALLIES, 0);
		if (won <= 0) {
			return;
		}
		int width = TALLY_HALF * 2 + 1;
		BlockPos newest = null;
		// (the Within) in the realm they came into
		BlockPos realm = com.jaymospowers.core.within.Within.centreOf(player.blockPosition());
		for (int i = 0; i < width * TALLY_ROWS; i++) {
			BlockPos at = realm.offset(-TALLY_HALF + i % width, i / width, TALLY_Z);
			BlockState want = i < won ? ZFighterChamberWorn.TALLY_WALL.defaultBlockState() : Blocks.QUARTZ_BRICKS.defaultBlockState();
			if (!chamber.getBlockState(at).is(want.getBlock())) {
				chamber.setBlock(at, want, Block.UPDATE_ALL);
			}
			if (i < won) {
				newest = at;
			}
		}
		String seen = ZFighterMemory.note(player, "talliesSeen");
		if (newest != null && !String.valueOf(won).equals(seen)) {
			ZFighterMemory.note(player, "talliesSeen", String.valueOf(won));
			Vec3 at = Vec3.atCenterOf(newest);
			ZFighterSagaBeats.later(20, () -> ZFighterScenes.look(player, at, 60));
		}
	}

	// ---- every tick ------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (opening != null) {
			opening(opening);
		}
		tiles(server);
		Iterator<Map.Entry<LivingEntity, Integer>> wincing = WINCING.entrySet().iterator();
		while (wincing.hasNext()) {
			Map.Entry<LivingEntity, Integer> e = wincing.next();
			LivingEntity keeper = e.getKey();
			int left = e.getValue() - 1;
			if (left <= 0 || !keeper.isAlive()) {
				keeper.setShiftKeyDown(false);
				wincing.remove();
				continue;
			}
			e.setValue(left);
			keeper.setShiftKeyDown(true);
			keeper.setXRot(35.0F);
		}
		watchers(server);
		if (ZFighterLookoutBoss.on() && server.overworld().getGameTime() % HEARD_EVERY == 0) {
			ServerLevel chamber = server.getLevel(ZFighterSites.TIME_CHAMBER);
			if (chamber != null && !chamber.players().isEmpty()) {
				// the fight, faint behind the door (the Within: behind each realm's door that someone is in)
				SoundEvent[] fight = {SoundEvents.PLAYER_ATTACK_STRONG, SoundEvents.GENERIC_EXPLODE.value(), SoundEvents.MACE_SMASH_GROUND, SoundEvents.PLAYER_ATTACK_KNOCKBACK};
				SoundEvent sound = fight[chamber.getRandom().nextInt(fight.length)];
				java.util.Set<BlockPos> doors = new java.util.HashSet<>();
				for (ServerPlayer inside : chamber.players()) {
					doors.add(com.jaymospowers.core.within.Within.centreOf(inside.blockPosition()));
				}
				for (BlockPos door : doors) {
					chamber.playSound(null, door.getX() + 0.5, door.getY() + 1.0, door.getZ() + 0.5, sound, SoundSource.AMBIENT, 0.25F, 0.6F);
				}
			}
		}
	}
}
