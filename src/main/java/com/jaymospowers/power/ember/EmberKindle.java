package com.jaymospowers.power.ember;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Flames;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Seasons;
import com.jaymospowers.power.smoke.SmokeField;
import com.jaymospowers.power.smoke.SmokePower;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * (0.14.0) <b>Kindle</b>, the Emberborn's own fire (Jaymo's Kingdoms heritage; anyone of that blood, power or not).
 * Andy: "expand on emberborn, with a left click hold ability, and synergies merging smoke power into fire somehow".
 * Andy (2026-11-29): "frostborn's starter beam should instead be the heritage unlock ... not it's own left click ability
 * anymore. same with emberborn, it should instead work into their combo rotation". Every Emberborn has it
 * from the start (Andy, 2026-11-30: "Free for Emberborn"), as a bare-handed blow of the string ({@code compat.BloodClash}, {@link #blow}): as the blow lands, flame gushes from the palm in a short cone ({@link #START_REACH}
 * blocks, reaching {@link #FULL_REACH} over the first second). What it touches is set alight ({@link Flames}) and
 * takes a little fire damage every half second; it lights campfires, candles and TNT and melts snow and ice it meets.
 * (0.15.65, was never a block fire) Every {@link #FIRE_EVERY} ticks it starts a fire where it plays (on the block it
 * meets, or the ground under its tip). It costs hunger while it runs, and while it runs the held click never digs.
 * <p>
 * Each gush builds <b>heat</b> (0 to full in {@link #HEAT_TICKS} of flame; the client's bar over the crosshair), kept while
 * the string goes on ({@link #STRING_TICKS}) and cooling after. At full heat the flame burns white-hot (more damage), and a
 * gush that runs its course then ends by throwing the gathered heat as a
 * fireball ({@link EmberFireball}). Chilled (the heritage's cold weakness) the cone is half as long and heat builds
 * half as fast; in water or rain the flame only hisses steam.
 * <p>
 * With the Smoke power too, their own body is a heat source for their smoke ({@code SmokeHeat}), Kindle leaves sooty
 * smoke behind it, and the flame (or a fireball) meeting their own thick smoke sets off a flashover through the whole
 * cloud ({@link EmberFlashover}).
 * <p>
 * Sneak + left hold, bare-handed, is still Backdraft (asked for through {@code RaceHoldClient}, sent as {@link Kindle}).
 */
public final class EmberKindle {
	// ---- tuning ----
	/** The cone's reach (blocks) as it starts and once it's grown, over {@link #GROW_TICKS}. */
	public static final double START_REACH = 3.0, FULL_REACH = 5.0;
	public static final int GROW_TICKS = 20;
	/** The cone's half-width at the palm and how much wider it gets a block out (blocks). */
	static final double MOUTH = 0.25, SPREAD = 0.22;
	/** Ticks from cold to full heat, and from full heat back to cold once let go. */
	public static final int HEAT_TICKS = 60, COOL_TICKS = 40;
	/**
	 * (0.19.70) Kindle grows with you (Andy's Gemini handoff): four stages by experience level, from a spark at the start
	 * to a long gout at {@code STAGE_LEVELS[2]}+, and a Flame Avatar's ({@link FlameAvatar}) pillar of flame past all of
	 * them. Each stage's start and full reach (blocks), its damage (times {@link #DAMAGE}) and its ticks to full heat.
	 * Stage 3 is Kindle as it was before.
	 */
	static final int[] STAGE_LEVELS = {10, 20, 30};
	static final double[][] STAGE_REACH = {{1.5, 2.2}, {2.2, 3.5}, {START_REACH, FULL_REACH}, {4.0, 6.8}, {6.0, 11.0}};
	static final float[] STAGE_DAMAGE = {0.6F, 0.8F, 1.0F, 1.25F, 1.6F};
	static final int[] STAGE_HEAT_TICKS = {80, 70, HEAT_TICKS, 50, 40};
	/** Chilled: the cone is this share as long and heat builds this share as fast. */
	static final double CHILL_REACH = 0.5;
	static final float CHILL_HEAT = 0.5F;
	/** Biome temperature at or under which an Emberborn is chilled (Kingdoms' {@code Heritage.COLD}). */
	static final float COLD = 0.2F;
	/** Damage to what it catches every {@link #HIT_EVERY} ticks, and white-hot; how long they burn (seconds). */
	static final float DAMAGE = 1.0F, WHITE_DAMAGE = 2.0F;
	/** (0.15.31) Ember's fire damage in summer, as a factor, where there are seasons (Kitchen's); winter chills ({@link #chilled}). */
	static final float SUMMER_HEAT = 1.2F;
	static final int HIT_EVERY = 10, BURN_SECONDS = 3, WHITE_BURN_SECONDS = 5;
	/** How often (ticks) it lights or melts the block it plays on. */
	static final int BLOCK_EVERY = 5;
	/** Hunger a tick, and at or below this food it gutters out. */
	static final float EXHAUSTION = 0.03F;
	public static final int MIN_FOOD = 6;
	/** (0.15.65) How often (ticks) the stream starts a fire where it plays, and how far under its tip it looks for ground. */
	static final int FIRE_EVERY = 30, FIRE_DROP = 2;
	/** With the Smoke power: sooty smoke left behind every {@link #SMOKE_EVERY} ticks (before the power's own boost), and its least soot. */
	static final float SMOKE = 0.15F, SMOKE_SOOT = 0.7F;
	static final int SMOKE_EVERY = 4;
	/** The flame sets off a flashover in the user's own smoke at least this thick, and no nearer than this to the palm. */
	static final float FLASH_LEAST = 1.0F;
	static final double FLASH_NEAR = 1.5;
	/** (0.14.0) How often (ticks) the flame thaws freezing fog along it, every how far, and how wide (plus a little a block). */
	static final int THAW_EVERY = 5;
	static final double THAW_STEP = 1.0, THAW_RADIUS = 0.8;
	/** How often (ticks) the heritage is read off the Kingdoms tag. */
	static final int READ_EVERY = 20;
	/** Jaymo's Kingdoms' tag for the Emberborn heritage. */
	public static final String TAG = "jaymoskingdoms_heritage_emberborn";

	/** Of Emberborn blood (from Kingdoms' tag): the client needs it to hand the left hold to Kindle. Not saved. */
	public static final AttachmentType<Boolean> EMBER = AttachmentRegistry.create(JaymosPowers.id("emberborn"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Kindle's state, seen by all: the flame running ({@code on}: the arm held out) and the heat (0-1; the bar, white-hot). */
	public record State(boolean on, float heat) {
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, State::on, ByteBufCodecs.FLOAT, State::heat, State::new);
	}

	public static final AttachmentType<State> KINDLE = AttachmentRegistry.create(JaymosPowers.id("ember_kindle"),
		builder -> builder.syncWith(State.CODEC, AttachmentSyncPredicate.all()));

	/** Client → server: sneak + left hold, held ({@code on}: started or still held) or let go: Backdraft. */
	public record Kindle(boolean on) implements CustomPacketPayload {
		public static final Type<Kindle> TYPE = new Type<>(JaymosPowers.id("ember_kindle"));
		public static final StreamCodec<ByteBuf, Kindle> CODEC = ByteBufCodecs.BOOL.map(Kindle::new, Kindle::on);

		@Override
		public Type<Kindle> type() {
			return TYPE;
		}
	}

	/** Heat is kept this long after the last gush began (ticks: a whole looping string and more), then cools. */
	static final int STRING_TICKS = 100;

	/** One Emberborn's flame on the server. */
	private static final class Live {
		/** When this gush ends (game time): at full heat it throws the heat then. */
		long until;
		boolean on;
		/** (Backdraft) this held click already drew the air in. */
		boolean drawing;
		/** When the gush began (game time). */
		long since;
		float heat;
		/** The heat last synced, so it's only sent when it moves visibly. */
		float sent = -1.0F;
		boolean sentOn;
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	private EmberKindle() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Kindle.TYPE, Kindle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Kindle.TYPE, (payload, context) -> hold(context.player(), payload.on()));
		ServerTickEvents.END_SERVER_TICK.register(EmberKindle::serverTick);
		EmberHeat.init();
		EmberBackdraft.init();
		EmberShells.init();
		// (0.15.65) the held click never breaks a block while the flame runs (the client holds the digging back too)
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			Live live = LIVE.get(player.getUUID());
			return live == null || !live.on;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LIVE.clear();
			EmberFireball.clear();
			EmberFlashover.clear();
		});
	}

	/** Whether {@code player} is of Emberborn blood (either side: synced from Kingdoms' tag). */
	public static boolean ember(Player player) {
		return Boolean.TRUE.equals(player.getAttached(EMBER));
	}

	/** Whether {@code player}'s flame is running (either side). */
	public static boolean kindling(Player player) {
		State state = player.getAttached(KINDLE);
		return state != null && state.on();
	}

	/** {@code player}'s heat, 0-1 (either side). */
	public static float heat(Player player) {
		State state = player.getAttached(KINDLE);
		return state == null ? 0.0F : state.heat();
	}

	/**
	 * Chilled, the heritage's cold weakness. Powers can't call Jaymo's Kingdoms, so this reads the cold the way Kingdoms'
	 * {@code Heritage.chilled} does: a cold land (biome temperature at or under {@link #COLD}) or freezing.
	 */
	static boolean chilled(ServerPlayer player) {
		return player.getTicksFrozen() > 0 || player.level().getBiome(player.blockPosition()).value().getBaseTemperature() <= COLD
			|| Seasons.is(player, Seasons.Season.WINTER);
	}

	/** (0.15.31) Ember's fire damage from {@code owner}: {@link #SUMMER_HEAT} times as much in summer, where there are seasons. */
	static float seasonal(@org.jspecify.annotations.Nullable Entity owner, float damage) {
		// (Heat) the casting gauge's bonus on top
		float heat = owner instanceof Player player ? EmberHeat.factor(player) : 1.0F;
		return (Seasons.is(owner, Seasons.Season.SUMMER) ? damage * SUMMER_HEAT : damage) * heat;
	}

	private static void hold(ServerPlayer player, boolean on) {
		Live live = LIVE.computeIfAbsent(player.getUUID(), k -> new Live());
		if (!on) {
			live.drawing = false;
			return;
		}
		if (!live.on && usable(player)) {
			// (Backdraft) sneaking as it starts, the air is drawn in instead (once for the whole held click)
			if (player.isShiftKeyDown()) {
				if (!live.drawing) {
					live.drawing = true;
					EmberBackdraft.start(player);
				}
			}
		}
	}

	/**
	 * The flame gushes as one blow of {@code player}'s string, for {@code ticks}. It burns at
	 * once, before the blow itself lands (the string's blow ignores the wait between hits; the flame doesn't).
	 */
	public static void blow(ServerPlayer player, int ticks) {
		if (!usable(player)) {
			return;
		}
		Live live = LIVE.computeIfAbsent(player.getUUID(), k -> new Live());
		ServerLevel level = player.level();
		long now = level.getGameTime();
		live.on = true;
		live.since = now;
		live.until = now + ticks;
		EmberHeat.cast(player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8F, 0.7F);
		if (!player.isInWaterOrRain() && !com.jaymospowers.core.wet.Wet.soaked(player)) {
			double reach = STAGE_REACH[stage(player)][0] * (chilled(player) ? CHILL_REACH : 1.0);
			burn(player, level, palm(player), player.getViewVector(1.0F), reach, live.heat >= 1.0F);
		}
	}

	/**
	 * The Emberborn's gift on Kingdoms' Magic screen (Andy, 2026-11-30: "their utilities should be added to the magic
	 * screen"), by reflection: what they look at, within {@link #FULL_REACH}, is lit (a campfire, a candle, TNT), or snow and
	 * ice round it melt, or else a fire starts on it; freezing fog on the way thaws. True if it did anything.
	 */
	public static boolean touch(ServerPlayer player) {
		if (!ember(player) || !player.isAlive() || player.isSpectator() || !player.mayBuild() || player.isInWaterOrRain()
			|| com.jaymospowers.core.wet.Wet.soaked(player)
			|| !com.jaymospowers.core.wounds.LimbUse.usable(player, com.jaymospowers.core.wounds.LimbUse.MAIN_ARM)) {
			return false;
		}
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition(), look = player.getViewVector(1.0F);
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(FULL_REACH)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		double reach = hit.getLocation().distanceTo(eye);
		for (double t = 0.5; t <= reach; t += THAW_STEP) {
			SmokeField.thaw(level, eye.add(look.scale(t)), THAW_RADIUS + t * 0.15);
		}
		if (hit.getType() != HitResult.Type.BLOCK || !level.mayInteract(player, hit.getBlockPos())) {
			return false;
		}
		BlockPos at = hit.getBlockPos();
		BlockState before = level.getBlockState(at), above = level.getBlockState(at.above());
		touch(level, at, player);
		boolean done = level.getBlockState(at) != before || level.getBlockState(at.above()) != above;
		if (!done || !lightable(before) && !before.is(Blocks.TNT)) {
			for (BlockPos near : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
				if (level.mayInteract(player, near)) {
					done |= melt(level, near.immutable());
				}
			}
		}
		BlockPos face = at.relative(hit.getDirection());
		if (!done && level.mayInteract(player, face)) {
			done = ignite(level, face);
		}
		if (done) {
			Vec3 spot = hit.getLocation();
			level.sendParticles(ParticleTypes.FLAME, spot.x, spot.y, spot.z, 10, 0.15, 0.15, 0.15, 0.02);
			level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.5F, 1.2F);
		}
		return done;
	}

	/** The gush was cut short (a dash): the flame goes out, nothing thrown. */
	public static void end(ServerPlayer player) {
		Live live = LIVE.get(player.getUUID());
		if (live != null && live.on) {
			stop(player, live, false);
		}
	}

	/** Emberborn, alive, bare-handed, fed enough. */
	public static boolean usable(ServerPlayer player) {
		// (0.15.136) from the palm of the main hand: not with that arm gone
		return ember(player) && player.isAlive() && !player.isSpectator() && player.getMainHandItem().isEmpty()
			&& com.jaymospowers.core.wounds.LimbUse.usable(player, com.jaymospowers.core.wounds.LimbUse.MAIN_ARM)
			&& (player.getAbilities().instabuild || player.getFoodData().getFoodLevel() > MIN_FOOD);
	}

	/**
	 * (Abilities in strings) The palm's gathered heat loosed from a string's place: as lobbed shells ({@code shells}), else a
	 * fireball. Only at full heat; true if it went.
	 */
	public static boolean loose(ServerPlayer player, boolean shells) {
		Live live = LIVE.get(player.getUUID());
		if (live == null || live.heat < 1.0F || !usable(player)) {
			return false;
		}
		if (shells) {
			EmberShells.lob(player, palm(player));
		} else if (EmberFireball.throwFrom(player, palm(player))) {
			EmberHeat.cast(player);
		} else {
			return false;
		}
		live.heat = 0.0F;
		com.jaymospowers.combat.strings.AbilityLinks.went(player);
		return true;
	}

	/** The flame goes out; let go at full heat ({@code release}), the heat is thrown as a fireball. */
	private static void stop(ServerPlayer player, Live live, boolean release) {
		live.on = false;
		// (Cluster shells) let go at full heat while sneaking: the heat leaves as lobbed shells
		if (release && live.heat >= 1.0F && player.isAlive() && player.isShiftKeyDown()) {
			EmberShells.lob(player, palm(player));
			live.heat = 0.0F;
		} else if (release && live.heat >= 1.0F && player.isAlive() && EmberFireball.throwFrom(player, palm(player))) {
			EmberHeat.cast(player);
			live.heat = 0.0F;
		}
	}

	private static void serverTick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.tickCount % READ_EVERY == 0) {
				boolean ember = player.entityTags().contains(TAG);
				if (ember != ember(player)) {
					if (ember) {
						player.setAttached(EMBER, true);
					} else {
						player.removeAttached(EMBER);
					}
				}
			}
			Live live = LIVE.get(player.getUUID());
			if (live != null) {
				tick(player, live);
			}
		}
		// the players who left
		LIVE.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		EmberFireball.tick(server);
		EmberFlashover.tick();
	}

	private static void tick(ServerPlayer player, Live live) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (live.on && !usable(player)) {
			stop(player, live, false);
		} else if (live.on && (now >= live.until || now < live.since)) {
			stop(player, live, true);
		}
		boolean chilled = chilled(player);
		// (soaked through counts as the rain)
		boolean wet = player.isInWaterOrRain() || com.jaymospowers.core.wet.Wet.soaked(player);
		if (live.on) {
			if (!wet) {
				// (Blood Awakening) awakened, the heat builds in half the time
				live.heat = Math.min(1.0F, live.heat + (chilled ? CHILL_HEAT : 1.0F)
					/ com.jaymospowers.core.TreeLocks.wait(player, STAGE_HEAT_TICKS[stage(player)]));
			}
			flame(player, live, level, now, chilled, wet);
		} else if (now - live.since > STRING_TICKS || now < live.since) {
			live.heat = Math.max(0.0F, live.heat - 1.0F / COOL_TICKS);
		}
		sync(player, live);
	}

	/** Sends the state on when it changes visibly (heat in twentieths, rounded down: white-hot only when it is). */
	private static void sync(ServerPlayer player, Live live) {
		float shown = (float)Math.floor(live.heat * 20.0F) / 20.0F;
		if (shown == live.sent && live.on == live.sentOn) {
			return;
		}
		live.sent = shown;
		live.sentOn = live.on;
		if (!live.on && shown <= 0.0F) {
			player.removeAttached(KINDLE);
		} else {
			player.setAttached(KINDLE, new State(live.on, shown));
		}
	}

	/** Where the flame leaves the right palm: out in front, a little right and below the eyes. */
	static Vec3 palm(ServerPlayer player) {
		double yaw = Math.toRadians(player.getYRot());
		Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
		return player.getEyePosition().add(player.getViewVector(1.0F).scale(0.6)).add(right.scale(0.35)).add(0.0, -0.3, 0.0);
	}

	/** One tick of the stream: its look, what it burns, the blocks it lights or melts, the smoke it leaves. */
	private static void flame(ServerPlayer player, Live live, ServerLevel level, long now, boolean chilled, boolean wet) {
		if (!player.getAbilities().instabuild) {
			player.causeFoodExhaustion(EXHAUSTION);
		}
		Vec3 from = palm(player);
		// (0.15.136) a broken arm can't hold the stream steady
		Vec3 look = com.jaymospowers.core.wounds.LimbUse.sway(player, com.jaymospowers.core.wounds.LimbUse.MAIN_ARM, player.getViewVector(1.0F));
		double grown = Math.min(1.0, (now - live.since) / (double)GROW_TICKS);
		double[] stage = STAGE_REACH[stage(player)];
		double reach = (stage[0] + (stage[1] - stage[0]) * grown) * (chilled ? CHILL_REACH : 1.0);
		if (wet) {
			// in water or the rain the flame only hisses steam
			level.sendParticles(ParticleTypes.CLOUD, from.x, from.y, from.z, 2, 0.08, 0.08, 0.08, 0.02);
			if ((now - live.since) % 10 == 0) {
				level.playSound(null, from.x, from.y, from.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.6F);
			}
			return;
		}
		// a wall stops it short
		Vec3 end = from.add(look.scale(reach));
		HitResult wall = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			reach = wall.getLocation().distanceTo(from);
		}
		boolean white = live.heat >= 1.0F;
		particles(level, from, look, reach, white, player);
		if ((now - live.since) % THAW_EVERY == 0) {
			// (0.14.0) the flame thaws freezing fog (Cryokinesis' cold on smoke) all along it
			for (double t = 0.5; t <= reach; t += THAW_STEP) {
				SmokeField.thaw(level, from.add(look.scale(t)), THAW_RADIUS + t * 0.15);
			}
		}
		if ((now - live.since) % 20 == 0) {
			level.playSound(null, from.x, from.y, from.z, SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 0.9F, white ? 1.3F : 0.8F);
			level.playSound(null, from.x, from.y, from.z, SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 1.2F, 0.6F);
		}
		if ((now - live.since) % HIT_EVERY == 0) {
			burn(player, level, from, look, reach, white);
		}
		boolean blocks = (now - live.since) % BLOCK_EVERY == 0;
		// (0.15.65) Andy: "light fires at a slow tick for the flamethrower portion"
		boolean fire = (now - live.since) % FIRE_EVERY == FIRE_EVERY - 1;
		if (blocks || fire) {
			HitResult touched = level.clip(new ClipContext(from, from.add(look.scale(reach + 0.3)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
			BlockHitResult hit = touched instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b : null;
			if (blocks && hit != null) {
				touch(level, hit.getBlockPos(), player);
			}
			if (fire) {
				ignite(level, hit != null ? hit.getBlockPos().relative(hit.getDirection()) : BlockPos.containing(from.add(look.scale(reach))));
			}
		}
		if (Powers.has(player, SmokePower.INSTANCE)) {
			// smoke merged into fire: the flame leaves sooty smoke rising off it, and lights their own thick smoke
			if ((now - live.since) % SMOKE_EVERY == 0) {
				Vec3 behind = from.add(look.scale(Math.min(1.0, reach * 0.3))).add(0.0, 0.6, 0.0);
				SmokeField.puffSooty(level, behind, SMOKE, player, SMOKE_SOOT);
			}
			for (double t = FLASH_NEAR; t <= reach; t += 0.5) {
				BlockPos pos = BlockPos.containing(from.add(look.scale(t)));
				if (SmokeField.ownedDensity(level, pos.asLong(), player.getId()) >= FLASH_LEAST) {
					EmberFlashover.ignite(level, player, pos);
					break;
				}
			}
		}
	}

	private static void particles(ServerLevel level, Vec3 from, Vec3 look, double reach, boolean white, ServerPlayer player) {
		var random = level.getRandom();
		// the gush from the palm, carried along the look
		for (int i = 0; i < 3; i++) {
			double speed = 0.25 + random.nextDouble() * 0.2;
			level.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 0, look.x + random.nextGaussian() * 0.12,
				look.y + random.nextGaussian() * 0.12, look.z + random.nextGaussian() * 0.12, speed);
		}
		// the body of the cone, widening
		int along = (int)Math.ceil(reach * 1.6);
		for (int i = 0; i < along; i++) {
			double t = random.nextDouble() * reach;
			double width = AbilityPower.size(player, MOUTH) + AbilityPower.size(player, SPREAD) * t;
			Vec3 p = from.add(look.scale(t));
			level.sendParticles(white && random.nextInt(3) == 0 ? MagicFx.LIGHT : ParticleTypes.FLAME, p.x, p.y, p.z, 1,
				width * 0.5, width * 0.5, width * 0.5, 0.01);
		}
		if (random.nextInt(3) == 0) {
			Vec3 p = from.add(look.scale(random.nextDouble() * reach));
			level.sendParticles(ParticleTypes.LAVA, p.x, p.y, p.z, 1, 0.1, 0.1, 0.1, 0.0);
		}
		level.sendParticles(ParticleTypes.SMALL_FLAME, from.x, from.y, from.z, 1, 0.04, 0.04, 0.04, 0.01);
	}

	/** Everything living (and burnable) in the cone, in sight of the palm, is set alight and singed. */
	private static void burn(ServerPlayer player, ServerLevel level, Vec3 from, Vec3 look, double reach, boolean white) {
		Vec3 end = from.add(look.scale(reach));
		AABB box = new AABB(from, end).inflate(AbilityPower.size(player, MOUTH) + AbilityPower.size(player, SPREAD) * reach + 0.5);
		for (Entity entity : level.getEntities(player, box, e -> !e.isSpectator() && e.isAlive())) {
			Vec3 at = entity.getBoundingBox().getCenter();
			Vec3 off = at.subtract(from);
			double t = off.dot(look);
			if (t < 0.0 || t > reach + entity.getBbWidth() * 0.5) {
				continue;
			}
			double side = off.subtract(look.scale(t)).length();
			if (side > AbilityPower.size(player, MOUTH) + AbilityPower.size(player, SPREAD) * t + entity.getBbWidth() * 0.5) {
				continue;
			}
			if (level.clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS) {
				continue;
			}
			Flames.touch(level, entity, white ? WHITE_BURN_SECONDS : BURN_SECONDS, player);
			if (entity instanceof LivingEntity living) {
				living.hurtServer(level, level.damageSources().source(DamageTypes.IN_FIRE, player), seasonal(player, (white ? WHITE_DAMAGE : DAMAGE) * STAGE_DAMAGE[stage(player)]));
			}
		}
	}

	/** (0.19.70) {@code player}'s Kindle stage: 0-3 by experience level ({@link #STAGE_LEVELS}), 4 as a Flame Avatar. */
	public static int stage(Player player) {
		if (FlameAvatar.is(player)) {
			return STAGE_LEVELS.length + 1;
		}
		int stage = 0;
		while (stage < STAGE_LEVELS.length && player.experienceLevel >= STAGE_LEVELS[stage]) {
			stage++;
		}
		return stage;
	}

	/**
	 * Fire meets the block at {@code pos} (Kindle or a fireball): campfires, candles and candle cakes are lit, TNT is
	 * primed, snow melts away and ice to water (snow lying on it too). Nothing is ever set on fire.
	 */
	static void touch(ServerLevel level, BlockPos pos, ServerPlayer by) {
		BlockState state = level.getBlockState(pos);
		if (lightable(state)) {
			level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, true));
			level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.4F + 0.8F);
			return;
		}
		if (state.is(Blocks.TNT)) {
			level.removeBlock(pos, false);
			PrimedTnt tnt = new PrimedTnt(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, by);
			level.addFreshEntity(tnt);
			level.playSound(null, pos, SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 1.0F);
			return;
		}
		if (!melt(level, pos)) {
			melt(level, pos.above());
		}
	}

	/**
	 * (0.15.65) Starts one fire at {@code pos}, or the first spot under it (up to {@link #FIRE_DROP} blocks) where fire can
	 * stand: open air or grass, out of water, on something it can burn on. True if it did.
	 */
	static boolean ignite(ServerLevel level, BlockPos pos) {
		for (int dy = 0; dy <= FIRE_DROP; dy++) {
			BlockPos at = pos.below(dy);
			BlockState here = level.getBlockState(at);
			if (here.getBlock() instanceof BaseFireBlock) {
				return false;
			}
			if ((here.isAir() || here.canBeReplaced()) && here.getFluidState().isEmpty() && BaseFireBlock.canBePlacedAt(level, at, Direction.UP)) {
				level.setBlockAndUpdate(at, BaseFireBlock.getState(level, at));
				level.playSound(null, at, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.5F, 1.2F);
				return true;
			}
			if (!here.isAir() && !here.canBeReplaced()) {
				// solid: nothing further down is in reach of the flame
				return false;
			}
		}
		return false;
	}

	/** An unlit campfire, candle or candle cake, not under water. */
	private static boolean lightable(BlockState state) {
		if (!state.hasProperty(BlockStateProperties.LIT) || state.getValue(BlockStateProperties.LIT)) {
			return false;
		}
		if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
			return false;
		}
		String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		return path.endsWith("campfire") || path.endsWith("candle") || path.endsWith("candle_cake");
	}

	/** Snow at {@code pos} melts away, ice turns to water. True if it did. */
	private static boolean melt(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)) {
			level.removeBlock(pos, false);
		} else if (state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)) {
			level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
		} else {
			return false;
		}
		level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 4, 0.25, 0.2, 0.25, 0.02);
		level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.4F);
		return true;
	}
}
