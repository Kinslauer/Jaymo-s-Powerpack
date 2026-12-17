package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.WildRoom;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Android rebuild as scenes (Andy's Z Fighter beat sheet, D1 to D5, on {@link ZFighterAndroid}'s four steps):
 * <ul>
 * <li><b>D1, he sets up shop</b>: in a hollow near a fighter who has gone Super ({@link ZFighterAndroid#summon} takes the
 * lowest ground it tried), a whole bench dragged into the wild (block displays, gone when he is), sparks and a column of
 * smoke you notice from afar, the clank of his hammer. Come within {@link #SHOUT_FROM} and he shouts before you're near:
 * "You! Hold still!" Walk up, and he reads you his notes: he's been following you for days ({@link #watch}: how you hit,
 * fists, blade or ki; how often you were hit; how many you put down), aloud, page by page.</li>
 * <li><b>D2, the parts</b>: asked, he shows you the drawing (a parchment card by his bench, {@link #DRAWING_TICKS}) and
 * points at each part in turn: diamonds for the eyes, lightning rods for the spine, iron for the frame, redstone for the
 * blood, copper for the nerves. And one part from a wreck he knows of, not a shop: a crashed pod put out in the wild near
 * you ({@link #WRECK_MIN} to {@link #WRECK_MAX} blocks), its heart in a barrel in the torn shell, smoke rising from it
 * until the heart is taken, and a few monsters about once you come near. Your view is drawn its way as he says where.</li>
 * <li><b>D3, the test unit</b> copies you: the first kind of blow you throw (fists, a blade, ki) it throws back each time
 * you land one, and it takes those less; change how you fight and it falls behind (staggered, taking it full) until it has
 * seen {@link #LEARN} of the new kind. He calls the whole fight from his bench like a sports caller.</li>
 * <li><b>D4, the operation</b>: you sit on his table; the camera is yours lying there, looking up at him over you in his
 * goggles; the world goes dull and far but for his humming, sparks fly, and the light goes white at the end. Half way a
 * raider from the pods comes creeping up behind him for his work: you can't move, and must hail him (the hails wheel
 * reaches him on the table) before the raider gets there, or the raider knocks him down and runs, and the operation is
 * spoiled.</li>
 * <li><b>D5, rebuilt</b>: you stand and look down at your hands. He asks you to jump, to punch a tree, to say your name,
 * and writes each down. {@link #VISIT_AFTER} later he turns up wherever you are by day, unannounced, to look you over.</li>
 * </ul>
 */
public final class ZFighterRebuildBeats {
	// ---- tuning ----
	/** D1: how far off he shouts, how near you must be first for his notes, how often his bench smokes and clanks (ticks). */
	static final double SHOUT_FROM = 28.0, SHOUT_NEAR = 8.0, NOTES_NEAR = 4.5;
	static final int SMOKE_EVERY = 10, CLANK_EVERY = 45;
	/** The gap between his lines in a reading (ticks), how far his shout carries and his lines (blocks). */
	static final int LINE_GAP = 50;
	static final double SHOUT_HEARD = 40.0, HEARD = 24.0;
	/** D2: how long the drawing stands by him (ticks). */
	static final int DRAWING_TICKS = 900;
	/** D2: where the wreck lands (blocks from you), its size, and how near you come before its monsters stir. */
	static final int WRECK_MIN = 60, WRECK_MAX = 140, WRECK_SIZE = 9;
	static final double WRECK_WAKES = 28.0;
	static final int WRECK_FOES = 3;
	/** D3: blows of a new kind before the unit has it, the share of a copied kind's damage it keeps, the gaps (ticks). */
	static final int LEARN = 3;
	static final float COPIED_KEPT = 0.6F;
	static final int COPY_GAP = 20, CALL_GAP = 70, BEHIND_TICKS = 40;
	/** D3: what the unit's copied ki shot does. */
	static final float COPY_KI = 5.0F;
	/** D4: when the raider comes (operation ticks), from how far behind him, how fast he creeps, and how near is too near. */
	static final int RAIDER_AT = ZFighterAndroid.OPERATION_TICKS / 2;
	static final double RAIDER_FROM = 14.0, RAIDER_STEP = 0.07, RAIDER_REACH = 1.6;
	static final int RAIDER_FLEES = 70;
	/** D4: the hum's beat (ticks), and the white at the end (ticks). */
	static final int HUM_EVERY = 5, WHITE_TICKS = 34;
	/** D5: how long each ask waits (ticks), and the visit: after how long, how often looked for, how long he stays. */
	static final int ASK_TICKS = 400;
	static final long VISIT_AFTER = 10L * 24000L;
	static final int VISIT_EVERY = 600, VISIT_STAYS = 2400;
	static final double VISIT_FROM = 10.0, WALK = 0.11;
	static final int COLOR = ZFighterAndroid.COLOR;
	/** The hum, in semitones from F sharp (-1: a breath). */
	private static final int[] TUNE = {7, -1, 9, 11, -1, 9, 7, -1, 4, -1, 7, -1, -1, 2, 4, 7, -1, 9, -1, 7, -1, -1, -1, -1};

	/** On a wild bench's Tinkerer, his bench's props, the wreck's monsters, the raider, and the Tinkerer who has come to visit. */
	static final String WILD_TAG = "jaymospowers_scientist_wild", PROP_TAG = "jaymospowers_scientist_prop",
		WRECK_FOE_TAG = "jaymospowers_wreck_foe", RAIDER_TAG = "jaymospowers_bench_raider", VISIT_TAG = "jaymospowers_scientist_visit";
	/** On the wreck's heart. */
	static final String CORE_MARK = "jaymospowers_wreck_core";
	/** Memory notes: how you were watched, the wreck, when you were rebuilt and when he looked in. */
	static final String FIST = "watchFist", BLADE = "watchBlade", KI = "watchKi", HURT = "watchHurt", KILLS = "watchKills",
		SINCE = "watchSince", WRECK = "rebuildWreck", WRECK_WOKE = "rebuildWreckWoke", WRECK_TAKEN = "rebuildWreckTaken",
		REBUILT_AT = "rebuiltAt", CHECKED = "rebuildChecked";

	/** A wild bench: its Tinkerer, his props, who he's shouted at and read to. */
	private static final class Bench {
		final ServerLevel level;
		final UUID tinkerer;
		final List<Entity> props = new ArrayList<>();
		final Set<UUID> shouted = new HashSet<>(), read = new HashSet<>();

		Bench(ServerLevel level, UUID tinkerer) {
			this.level = level;
			this.tinkerer = tinkerer;
		}
	}

	/** A test unit copying its fighter. */
	private static final class Copy {
		final UUID owner, scientist;
		final Map<String, Integer> seen = new HashMap<>();
		@Nullable String first;
		long lastCopy, lastCall, started;
		boolean half, low;

		Copy(UUID owner, UUID scientist, long started) {
			this.owner = owner;
			this.scientist = scientist;
			this.started = started;
		}
	}

	/** An operation's scene: who stands over you, where he stood, the raider. */
	private static final class Table {
		LivingEntity held;
		Vec3 post;
		float postYaw;
		Vec3 eye;
		@Nullable Mob raider;
		/** 0 none yet, 1 creeping up, 2 seen off, 3 got him. */
		int raid;
		int hum;

		Table(LivingEntity held, Vec3 eye) {
			this.held = held;
			this.post = held.position();
			this.postYaw = held.getYRot();
			this.eye = eye;
		}
	}

	/** A raider running off from {@code from}, and the ticks till he's gone. */
	private static final class Running {
		final Mob raider;
		final Vec3 from;
		int ticks = RAIDER_FLEES;

		Running(Mob raider, Vec3 from) {
			this.raider = raider;
			this.from = from;
		}
	}

	/** D5's asks, one at a time. */
	private static final class Checkup {
		final LivingEntity tinkerer;
		@Nullable Vec3 post;
		float postYaw;
		/** 0 hands, 1 jump, 2 tree, 3 name, 4 done. */
		int step, ticks;
		/** Ticks before the next ask, and what it is. */
		int pause;
		@Nullable String next;
		int jumps;
		boolean done, anyBlock;
		@Nullable String said;

		Checkup(LivingEntity tinkerer) {
			this.tinkerer = tinkerer;
		}
	}

	/** A visit, walking up or away. */
	private static final class Visit {
		final LivingEntity tinkerer;
		int ticks;
		boolean leaving;

		Visit(LivingEntity tinkerer) {
			this.tinkerer = tinkerer;
		}
	}

	private static final Map<UUID, Bench> BENCHES = new HashMap<>();
	private static final Map<UUID, Copy> COPIES = new HashMap<>();
	private static final Map<UUID, Table> TABLES = new HashMap<>();
	private static final Map<UUID, Checkup> CHECKUPS = new HashMap<>();
	private static final Map<UUID, Visit> VISITS = new HashMap<>();
	private static final List<Running> RUNNING = new ArrayList<>();
	/** Drawings standing, and when they go. */
	private static final Map<Display.TextDisplay, Long> DRAWINGS = new HashMap<>();

	private ZFighterRebuildBeats() {
	}

	static void init() {
		ZFighterOldFace.init();
		ServerTickEvents.END_SERVER_TICK.register(ZFighterRebuildBeats::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F || !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			Entity by = source.getEntity();
			if (by instanceof ServerPlayer p && p != entity && ZFighterAndroid.eligible(p)) {
				watch(p, kind(p, source));
			}
			if (entity instanceof ServerPlayer p && by != null && by != p && ZFighterAndroid.eligible(p)) {
				watch(p, HURT);
			}
			copied(level, entity, source, taken);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer p && p != entity && ZFighterAndroid.eligible(p)) {
				watch(p, KILLS);
			}
		});
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			if (!level.isClientSide() && player instanceof ServerPlayer sp) {
				Checkup c = CHECKUPS.get(sp.getUUID());
				if (c != null && c.step == 2 && !c.done && (c.anyBlock || level.getBlockState(pos).is(BlockTags.LOGS))) {
					c.done = true;
				}
			}
			return InteractionResult.PASS;
		});
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
			Checkup c = CHECKUPS.get(sender.getUUID());
			if (c != null && c.step == 3 && !c.done) {
				String said = message.signedContent().strip();
				c.said = said.length() > 24 ? said.substring(0, 24) : said;
				c.done = !said.isEmpty();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Bench b : BENCHES.values()) {
				for (Entity e : b.props) {
					e.discard();
				}
			}
			for (Map.Entry<UUID, Table> e : TABLES.entrySet()) {
				release(e.getValue());
			}
			for (Display.TextDisplay d : DRAWINGS.keySet()) {
				d.discard();
			}
			for (Visit v : VISITS.values()) {
				v.tinkerer.discard();
			}
			for (Running r : RUNNING) {
				r.raider.discard();
			}
			RUNNING.clear();
			BENCHES.clear();
			COPIES.clear();
			TABLES.clear();
			CHECKUPS.clear();
			VISITS.clear();
			DRAWINGS.clear();
		});
	}

	// ---------------------------------------------------------------- D1: watched, and the bench

	/** What kind of blow {@code source} was from {@code player}: ki (or anything thrown), a blade, or fists. */
	private static String kind(ServerPlayer player, net.minecraft.world.damagesource.DamageSource source) {
		if (source.is(ZFighterKi.KI) || source.getDirectEntity() != player) {
			return KI;
		}
		return player.getMainHandItem().isEmpty() ? FIST : BLADE;
	}

	/** One more of {@code what} in his notes on {@code player}. */
	private static void watch(ServerPlayer player, String what) {
		if (ZFighterMemory.note(player, SINCE).isEmpty()) {
			ZFighterMemory.note(player, SINCE, Long.toString(player.level().getGameTime()));
		}
		ZFighterMemory.bump(player, what);
	}

	/**
	 * (From {@link ZFighterAndroid#summon}) {@code npc} has just set up in the wild: his bench dragged out beside him (a
	 * smithing table, an anvil, a lightning rod and a lantern, as block displays that go when he does).
	 */
	static void setUp(ServerLevel level, Entity npc) {
		npc.addTag(WILD_TAG);
		Bench bench = new Bench(level, npc.getUUID());
		float yaw = npc.getYRot();
		Vec3 front = Vec3.directionFromRotation(0.0F, yaw).multiply(1.0, 0.0, 1.0).normalize();
		Vec3 side = new Vec3(-front.z, 0.0, front.x);
		Vec3 at = npc.position().add(front.scale(1.2));
		bench.props.add(prop(level, at, yaw, Blocks.SMITHING_TABLE.defaultBlockState(), 1.0F));
		bench.props.add(prop(level, at.add(0.0, 1.0, 0.0).add(side.scale(0.25)), yaw, Blocks.LIGHTNING_ROD.waxed().unaffected().defaultBlockState(), 0.7F));
		bench.props.add(prop(level, at.add(side.scale(1.0)), yaw + 90.0F, Blocks.ANVIL.defaultBlockState(), 1.0F));
		bench.props.add(prop(level, at.add(side.scale(-0.9)), yaw, Blocks.LANTERN.defaultBlockState(), 0.8F));
		bench.props.removeIf(java.util.Objects::isNull);
		BENCHES.put(npc.getUUID(), bench);
	}

	private static @Nullable Entity prop(ServerLevel level, Vec3 at, float yaw, BlockState state, float scale) {
		Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		d.setBlockState(state);
		d.setTransformation(new Transformation(new Vector3f(-0.5F * scale, 0.0F, -0.5F * scale), new Quaternionf(), new Vector3f(scale), null));
		d.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		d.addTag(PROP_TAG);
		return level.addFreshEntity(d) ? d : null;
	}

	/** Each tick: the benches, the wrecks, the tests, the tables, the asks and the visits. */
	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 200 == 0) {
			sweep(server);
		}
		if (now % SMOKE_EVERY == 0) {
			benches(now);
			wrecks(server, now);
		}
		if (now % 20 == 0) {
			tests(server, now);
		}
		checkups(server);
		visits(server, now);
		RUNNING.removeIf(ZFighterRebuildBeats::flee);
		DRAWINGS.entrySet().removeIf(e -> {
			if (now >= e.getValue() || e.getKey().isRemoved()) {
				e.getKey().discard();
				return true;
			}
			return false;
		});
	}

	/** Every ten seconds: benches whose Tinkerer is gone lose their props; wild Tinkerers not yet known (a restart) are found. */
	private static void sweep(MinecraftServer server) {
		for (Iterator<Bench> it = BENCHES.values().iterator(); it.hasNext(); ) {
			Bench b = it.next();
			Entity t = b.level.getEntity(b.tinkerer);
			if (t == null || !t.isAlive()) {
				for (Entity e : b.props) {
					e.discard();
				}
				it.remove();
			}
		}
		for (ServerLevel level : server.getAllLevels()) {
			List<Entity> stray = new ArrayList<>();
			for (Entity e : level.getAllEntities()) {
				if (e.entityTags().contains(WILD_TAG) && e.isAlive() && !BENCHES.containsKey(e.getUUID())) {
					BENCHES.put(e.getUUID(), new Bench(level, e.getUUID()));
				} else if (e.entityTags().contains(PROP_TAG) && !owned(e)) {
					stray.add(e);
				}
			}
			for (Entity e : stray) {
				// a prop left over a restart: its Tinkerer, if still there, has his bench found again
				Bench near = null;
				for (Bench b : BENCHES.values()) {
					Entity t = b.level == level ? level.getEntity(b.tinkerer) : null;
					if (t != null && t.distanceToSqr(e) < 9.0) {
						near = b;
					}
				}
				if (near != null) {
					near.props.add(e);
				} else {
					e.discard();
				}
			}
		}
	}

	private static boolean owned(Entity prop) {
		for (Bench b : BENCHES.values()) {
			if (b.props.contains(prop)) {
				return true;
			}
		}
		return false;
	}

	/** The wild benches: smoke and sparks, his hammer, the shout, the notes. */
	private static void benches(long now) {
		for (Bench b : BENCHES.values()) {
			if (!(b.level.getEntity(b.tinkerer) instanceof LivingEntity t) || !t.isAlive()) {
				continue;
			}
			ServerLevel level = b.level;
			Vec3 bench = b.props.isEmpty() ? t.position() : b.props.get(0).position();
			level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, false, bench.x, bench.y + 1.4, bench.z, 1, 0.15, 0.1, 0.15, 0.01);
			if (level.getRandom().nextInt(3) == 0) {
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, bench.x, bench.y + 1.05, bench.z, 6, 0.2, 0.1, 0.2, 0.2);
			}
			if (now % CLANK_EVERY == 0 && !TABLES.values().stream().anyMatch(tb -> tb.held == t)) {
				level.playSound(null, bench.x, bench.y + 1.0, bench.z, SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.45F, 1.3F + level.getRandom().nextFloat() * 0.3F);
				t.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			for (ServerPlayer p : level.players()) {
				if (!ZFighterAndroid.eligible(p) || ZFighterAndroid.stage(p) != 0) {
					continue;
				}
				double d = p.distanceTo(t);
				if (d < SHOUT_FROM && d > SHOUT_NEAR && b.shouted.add(p.getUUID())) {
					face(t, p.position(), 0.0F);
					say(p, t, Component.translatable("rebuild.jaymospowers.shout"), SHOUT_HEARD);
					level.playSound(null, t.getX(), t.getY() + 1.6, t.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.2F, 0.8F);
				} else if (d < NOTES_NEAR && b.read.add(p.getUUID())) {
					b.shouted.add(p.getUUID());
					notes(p, t);
				}
			}
		}
	}

	/** He reads you his notes on how you fight, a page at a time. */
	private static void notes(ServerPlayer player, LivingEntity t) {
		long since = parse(ZFighterMemory.note(player, SINCE), player.level().getGameTime());
		long days = Math.max(1L, (player.level().getGameTime() - since) / 24000L + 1L);
		int fist = ZFighterMemory.count(player, FIST), blade = ZFighterMemory.count(player, BLADE), ki = ZFighterMemory.count(player, KI);
		int blows = fist + blade + ki, hurt = ZFighterMemory.count(player, HURT), kills = ZFighterMemory.count(player, KILLS);
		List<Component> pages = new ArrayList<>();
		pages.add(Component.translatable("rebuild.jaymospowers.notes.open", days));
		if (blows < 5) {
			pages.add(Component.translatable("rebuild.jaymospowers.notes.style.few"));
		} else {
			int most = Math.max(fist, Math.max(blade, ki));
			String style = most == ki ? "ki" : most == blade ? "blade" : "fist";
			pages.add(Component.translatable("rebuild.jaymospowers.notes.style." + style, Math.round(most * 10.0F / blows)));
		}
		pages.add(Component.translatable(hurt >= 20 ? "rebuild.jaymospowers.notes.hurt.many" : hurt >= 5 ? "rebuild.jaymospowers.notes.hurt.some"
			: "rebuild.jaymospowers.notes.hurt.few", hurt));
		pages.add(kills > 0 ? Component.translatable("rebuild.jaymospowers.notes.kills", kills) : Component.translatable("rebuild.jaymospowers.notes.kills.none"));
		pages.add(Component.translatable("rebuild.jaymospowers.notes.close"));
		for (int i = 0; i < pages.size(); i++) {
			Component page = pages.get(i);
			ZFighterSagaBeats.later(i * LINE_GAP + 1, () -> {
				if (t.isAlive() && !player.isRemoved()) {
					face(t, player.position(), 25.0F);
					t.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					t.level().playSound(null, t.getX(), t.getY() + 1.2, t.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.9F, 1.0F);
					say(player, t, page, HEARD);
				}
			});
		}
	}

	// ---------------------------------------------------------------- D2: the drawing, and the wreck

	/** (From {@link ZFighterAndroid}'s talk, on the offer) The drawing by his bench, each part pointed at, and the wreck. */
	static void offer(ServerPlayer player, Entity scientist) {
		ServerLevel level = player.level();
		drawing(level, scientist);
		String[] parts = {"eyes", "spine", "frame", "blood", "nerves"};
		say(player, scientist, Component.translatable("rebuild.jaymospowers.drawing.open"), HEARD);
		for (int i = 0; i < parts.length; i++) {
			String part = parts[i];
			ZFighterSagaBeats.later((i + 1) * 40, () -> {
				if (scientist.isAlive() && !player.isRemoved()) {
					if (scientist instanceof LivingEntity t) {
						t.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					}
					say(player, scientist, Component.translatable("rebuild.jaymospowers.drawing." + part), HEARD);
				}
			});
		}
		BlockPos wreck = wreck(player);
		ZFighterSagaBeats.later((parts.length + 1) * 40 + 10, () -> {
			if (!scientist.isAlive() || player.isRemoved()) {
				return;
			}
			if (wreck == null) {
				say(player, scientist, Component.translatable("rebuild.jaymospowers.drawing.heart_none"), HEARD);
				return;
			}
			say(player, scientist, Component.translatable("rebuild.jaymospowers.drawing.heart",
				Component.translatable("rebuild.jaymospowers.dir." + compass(player.position(), Vec3.atCenterOf(wreck)))), HEARD);
			ZFighterScenes.look(player, Vec3.atCenterOf(wreck).add(0.0, 8.0, 0.0), 50);
		});
	}

	/** The drawing: a parchment card at {@code scientist}'s side, the parts written against the body. */
	private static void drawing(ServerLevel level, Entity scientist) {
		Display.TextDisplay d = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
		if (d == null) {
			return;
		}
		MutableComponent text = Component.translatable("rebuild.jaymospowers.drawing.card.title").withStyle(Style.EMPTY.withColor(0x3A2A18).withBold(true));
		for (String part : new String[] {"eyes", "spine", "frame", "blood", "nerves", "heart"}) {
			text.append(Component.literal("\n")).append(Component.translatable("rebuild.jaymospowers.drawing.card." + part).withStyle(Style.EMPTY.withColor(0x3A2A18).withBold(false)));
		}
		CompoundTag tag = new CompoundTag();
		ComponentSerialization.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), text).result().ifPresent(encoded -> tag.put("text", encoded));
		tag.putString("billboard", "center");
		tag.putInt("background", 0xF0E6D8B4);
		tag.putInt("line_width", 220);
		tag.putString("alignment", "left");
		d.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		Vec3 front = Vec3.directionFromRotation(0.0F, scientist.getYRot()).multiply(1.0, 0.0, 1.0).normalize();
		Vec3 at = scientist.position().add(new Vec3(-front.z, 0.0, front.x).scale(1.1)).add(front.scale(0.4)).add(0.0, 1.5, 0.0);
		d.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		if (level.addFreshEntity(d)) {
			DRAWINGS.put(d, level.getGameTime() + DRAWING_TICKS);
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 0.8F);
	}

	/** {@code player}'s wreck: put out in the wild now if it isn't yet; null if there was no ground for it. */
	private static @Nullable BlockPos wreck(ServerPlayer player) {
		String kept = ZFighterMemory.note(player, WRECK);
		if (!kept.isEmpty()) {
			long at = parse(kept, Long.MIN_VALUE);
			return at == Long.MIN_VALUE ? null : BlockPos.of(at);
		}
		ServerLevel level = player.level();
		if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			level = level.getServer().overworld();
		}
		BlockPos origin = WildRoom.find(level, player.level() == level ? player.blockPosition() : level.getRespawnData().pos(), WRECK_MIN, WRECK_MAX,
			WRECK_SIZE, WRECK_SIZE, 4, player.getRandom());
		if (origin == null) {
			ZFighterMemory.note(player, WRECK, "none");
			return null;
		}
		BlockPos centre = build(level, origin, player.getRandom());
		ZFighterMemory.note(player, WRECK, Long.toString(centre.asLong()));
		ZFighterMemory.note(player, WRECK_WOKE, "");
		ZFighterMemory.note(player, WRECK_TAKEN, "");
		return centre;
	}

	/** The crashed pod: a scorched crater, the torn shell in its middle, the barrel with the heart, wreckage about. Its middle. */
	private static BlockPos build(ServerLevel level, BlockPos origin, RandomSource random) {
		int half = WRECK_SIZE / 2;
		BlockPos c = origin.offset(half, 0, half);
		int ground = origin.getY() - 1;
		BlockState[] scorch = {Blocks.COARSE_DIRT.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(), Blocks.TUFF.defaultBlockState(),
			Blocks.BLACKSTONE.defaultBlockState()};
		for (int dx = -half; dx <= half; dx++) {
			for (int dz = -half; dz <= half; dz++) {
				double r = Math.sqrt(dx * dx + dz * dz);
				if (r > half + 0.3) {
					continue;
				}
				// plants and snow cleared off it
				for (int dy = 0; dy < 3; dy++) {
					BlockPos above = new BlockPos(c.getX() + dx, ground + 1 + dy, c.getZ() + dz);
					if (level.getBlockState(above).canBeReplaced()) {
						level.setBlock(above, Blocks.AIR.defaultBlockState(), 3);
					}
				}
				BlockPos top = new BlockPos(c.getX() + dx, ground, c.getZ() + dz);
				if (r <= 2.6) {
					// the crater's bowl, a block down
					level.setBlock(top, Blocks.AIR.defaultBlockState(), 3);
					level.setBlock(top.below(), r <= 1.5 ? Blocks.BLACKSTONE.defaultBlockState() : scorch[random.nextInt(scorch.length)], 3);
				} else if (random.nextFloat() < 0.8F) {
					level.setBlock(top, scorch[random.nextInt(scorch.length)], 3);
				}
			}
		}
		int floor = ground - 1;
		BlockState shell = Blocks.CUT_COPPER.waxed().weathered().defaultBlockState();
		// the shell, torn open on one side and over the top
		int[][] ring = {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}};
		for (int[] p : ring) {
			level.setBlock(new BlockPos(c.getX() + p[0], floor + 1, c.getZ() + p[1]), shell, 3);
		}
		level.setBlock(new BlockPos(c.getX() - 1, floor + 2, c.getZ()), shell, 3);
		level.setBlock(new BlockPos(c.getX(), floor + 2, c.getZ() - 1), shell, 3);
		level.setBlock(new BlockPos(c.getX() - 1, floor + 2, c.getZ() - 1), Blocks.IRON_BARS.defaultBlockState(), 3);
		// the barrel, the heart in it
		BlockPos barrel = new BlockPos(c.getX(), floor + 1, c.getZ());
		level.setBlock(barrel, Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, Direction.UP), 3);
		if (level.getBlockEntity(barrel) instanceof BarrelBlockEntity box) {
			box.setItem(13, core());
			box.setItem(4, new ItemStack(Items.COPPER_INGOT, 3 + random.nextInt(4)));
			box.setItem(22, new ItemStack(Items.IRON_NUGGET, 4 + random.nextInt(8)));
		}
		// wreckage thrown about
		BlockState[] junk = {Blocks.IRON_BARS.defaultBlockState(), Blocks.IRON_CHAIN.defaultBlockState(), Blocks.LIGHTNING_ROD.waxed().unaffected().defaultBlockState(), shell};
		for (int i = 0; i < 6; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			double r = 3.0 + random.nextDouble() * 1.5;
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.offset(Mth.floor(Math.cos(a) * r), 0, Mth.floor(Math.sin(a) * r)));
			if (level.getBlockState(at).canBeReplaced() && level.getFluidState(at).isEmpty()) {
				level.setBlock(at, junk[random.nextInt(junk.length)], 3);
			}
		}
		return barrel;
	}

	/** The pod's heart: what he wants out of the wreck. A new stack each time. */
	static ItemStack core() {
		ItemStack heart = new ItemStack(Items.HEART_OF_THE_SEA);
		heart.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymospowers.pod_heart").withStyle(Style.EMPTY.withItalic(false).withColor(COLOR)));
		CompoundTag mark = new CompoundTag();
		mark.putBoolean(CORE_MARK, true);
		heart.set(DataComponents.CUSTOM_DATA, CustomData.of(mark));
		return heart;
	}

	static boolean isCore(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(CORE_MARK, false);
	}

	/** Whether {@code player} owes him the wreck's heart (a wreck was put out for them). */
	static boolean wantsCore(ServerPlayer player) {
		String kept = ZFighterMemory.note(player, WRECK);
		return !kept.isEmpty() && !"none".equals(kept);
	}

	/** The slot {@code player} carries the heart in, or -1. */
	static int coreSlot(ServerPlayer player) {
		var inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (isCore(inv.getItem(i))) {
				return i;
			}
		}
		return -1;
	}

	/** The wrecks of players on the parts step: smoke until the heart's taken, and its monsters once you're near. */
	private static void wrecks(MinecraftServer server, long now) {
		ServerLevel level = server.overworld();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ZFighterAndroid.stage(player) != ZFighterAndroid.PARTS_STAGE || !wantsCore(player)) {
				continue;
			}
			BlockPos at = BlockPos.of(parse(ZFighterMemory.note(player, WRECK), 0L));
			if (ZFighterMemory.note(player, WRECK_TAKEN).isEmpty()) {
				if (coreSlot(player) >= 0) {
					ZFighterMemory.note(player, WRECK_TAKEN, "1");
				} else if (level.hasChunkAt(at)) {
					level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, false, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, 1, 0.3, 0.1, 0.3, 0.01);
					if (now % 40 == 0) {
						level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 4, 0.6, 0.3, 0.6, 0.15);
					}
				}
			}
			if (player.level() == level && ZFighterMemory.note(player, WRECK_WOKE).isEmpty() && player.distanceToSqr(Vec3.atCenterOf(at)) < WRECK_WAKES * WRECK_WAKES) {
				ZFighterMemory.note(player, WRECK_WOKE, "1");
				foes(level, at, player);
			}
		}
	}

	/** A few monsters about the wreck, stirring as you come. */
	private static void foes(ServerLevel level, BlockPos at, ServerPlayer player) {
		List<EntityType<? extends Mob>> kinds = List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.SPIDER, EntityTypes.HUSK);
		RandomSource random = level.getRandom();
		for (int i = 0; i < WRECK_FOES; i++) {
			double a = Math.PI * 2.0 * i / WRECK_FOES + random.nextDouble();
			BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.offset(Mth.floor(Math.cos(a) * 5.0), 0, Mth.floor(Math.sin(a) * 5.0)));
			Mob foe = kinds.get(random.nextInt(kinds.size())).spawn(level, spot, EntitySpawnReason.EVENT);
			if (foe != null) {
				foe.setPersistenceRequired();
				foe.addTag(WRECK_FOE_TAG);
				foe.setTarget(player);
			}
		}
	}

	// ---------------------------------------------------------------- D3: the test unit copies you, and he calls it

	/** (From {@link ZFighterAndroid}'s test) {@code unit} is set on {@code player}; {@code scientist} calls it. */
	static void testBegins(ServerPlayer player, LivingEntity unit, Entity scientist) {
		Copy c = new Copy(player.getUUID(), scientist.getUUID(), player.level().getGameTime());
		COPIES.put(unit.getUUID(), c);
		call(player, c, "start", true);
	}

	/** (From {@link ZFighterAndroid}'s test) The test is over: won, or not. */
	static void testEnds(ServerPlayer player, UUID unit, boolean won) {
		Copy c = COPIES.remove(unit);
		if (c != null) {
			call(player, c, won ? "win" : "fail", true);
		}
	}

	/** A blow landed: on the unit by its fighter (copied, or it falls behind), or on the fighter by the unit (called). */
	private static void copied(ServerLevel level, LivingEntity entity, net.minecraft.world.damagesource.DamageSource source, float taken) {
		Copy hitUnit = COPIES.get(entity.getUUID());
		if (hitUnit != null && source.getEntity() instanceof ServerPlayer player && player.getUUID().equals(hitUnit.owner)) {
			String kind = kind(player, source);
			int n = hitUnit.seen.merge(kind, 1, Integer::sum);
			long now = level.getGameTime();
			if (hitUnit.first == null) {
				hitUnit.first = kind;
			}
			boolean has = kind.equals(hitUnit.first) || n > LEARN;
			if (has) {
				// it has this one: it takes it lighter and throws it straight back
				entity.heal(taken * (1.0F - COPIED_KEPT));
				if (now - hitUnit.lastCopy >= COPY_GAP && entity instanceof Mob unit && entity.isAlive()) {
					hitUnit.lastCopy = now;
					throwBack(level, unit, player, kind);
					call(player, hitUnit, n == LEARN + 1 ? "caught" : "copy", false);
				}
			} else {
				// something new: it falls behind
				entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, BEHIND_TICKS, 3, false, false));
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, entity.getX(), entity.getY() + entity.getBbHeight() * 0.7, entity.getZ(), 10, 0.4, 0.4, 0.4, 0.2);
				if (n == 1) {
					level.playSound(null, entity.getX(), entity.getY() + 1.5, entity.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 0.8F, 1.6F);
					call(player, hitUnit, "behind", true);
				}
			}
			if (!hitUnit.half && entity.getHealth() < entity.getMaxHealth() * 0.5F) {
				hitUnit.half = true;
				call(player, hitUnit, "half", false);
			}
			return;
		}
		if (entity instanceof ServerPlayer player && source.getEntity() != null) {
			Copy c = COPIES.get(source.getEntity().getUUID());
			if (c != null && c.owner.equals(player.getUUID()) && taken >= 3.0F) {
				call(player, c, "hurt", false);
			}
		}
	}

	/** The unit throws {@code kind} back at {@code player}: a blow if near, else a shot of light like your ki. */
	private static void throwBack(ServerLevel level, Mob unit, ServerPlayer player, String kind) {
		unit.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (!KI.equals(kind) && unit.distanceTo(player) < 4.0) {
			unit.doHurtTarget(level, player);
			return;
		}
		if (unit.hasLineOfSight(player)) {
			Vec3 from = unit.position().add(0.0, unit.getBbHeight() * 0.65, 0.0);
			MagicFx.beam(level, from, player.position().add(0.0, player.getBbHeight() * 0.5, 0.0), 0.22F, COLOR, 6);
			level.playSound(null, from.x, from.y, from.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.0F, 1.7F);
			player.hurtServer(level, level.damageSources().mobAttack(unit), COPY_KI);
		}
	}

	/** Once a second: his call when time's running short. */
	private static void tests(MinecraftServer server, long now) {
		for (Copy c : COPIES.values()) {
			ServerPlayer player = server.getPlayerList().getPlayer(c.owner);
			if (player != null && !c.low && now - c.started > ZFighterAndroid.TEST_LIFE - 1200) {
				c.low = true;
				call(player, c, "time", true);
			}
		}
	}

	/** He calls the fight ({@code rebuild.jaymospowers.call.<what>.N}), no oftener than {@link #CALL_GAP} unless it {@code must}. */
	private static void call(ServerPlayer player, Copy c, String what, boolean must) {
		long now = player.level().getGameTime();
		if (!must && now - c.lastCall < CALL_GAP) {
			return;
		}
		Entity t = player.level().getEntity(c.scientist);
		if (t == null || !t.isAlive()) {
			return;
		}
		c.lastCall = now;
		int n = switch (what) {
			case "copy", "hurt", "behind" -> 3;
			case "start", "win", "half" -> 2;
			default -> 1;
		};
		Component line = Component.translatable("rebuild.jaymospowers.call." + what + "." + player.getRandom().nextInt(n));
		// a call is a bubble only: in chat it would bury the fight
		ZFighterKingdoms.say(t, line.copy().withStyle(ChatFormatting.AQUA), COLOR, HEARD * 2.0);
		if (t instanceof LivingEntity living && player.getRandom().nextBoolean()) {
			living.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
	}

	// ---------------------------------------------------------------- D4: the table

	/** (From {@link ZFighterAndroid#operate}) You sit on his table; he stands over you; the camera is yours, looking up. */
	static void tableBegins(ServerPlayer player, Entity scientist) {
		if (!(scientist instanceof LivingEntity t)) {
			return;
		}
		Meditate.sitHere(player);
		// (seated: the eyes a little under a standing player's)
		Vec3 eye = player.position().add(0.0, 0.85, 0.0);
		Table table = new Table(t, eye);
		TABLES.put(player.getUUID(), table);
		t.addTag(ZFighterPotentialRite.LED_TAG);
		if (t instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		stand(player, table);
		ZFighterScenes.low(player, eye, t, RAIDER_AT + 4);
		ZFighterScenes.muffle(player, ZFighterAndroid.OPERATION_TICKS + RAIDER_FROM_TICKS + 80);
	}

	/** How long the raider's creep can take at most (ticks). */
	static final int RAIDER_FROM_TICKS = (int)Math.ceil((RAIDER_FROM + 2.0) / RAIDER_STEP);
	/** What a tick of the table does to the operation. */
	static final int GO_ON = 0, HOLD = 1, SPOILED = 2;

	/** (From {@link ZFighterAndroid}'s operations, each tick) The scene at the table; {@link #HOLD} while the raider's about. */
	static int tableTick(ServerPlayer player, Entity scientist, int ticks) {
		Table table = TABLES.get(player.getUUID());
		if (table == null || !(scientist instanceof LivingEntity t)) {
			return GO_ON;
		}
		ServerLevel level = player.level();
		if (table.held != t) {
			// (his echo took over from him: the new one stands where he stood)
			release(table);
			table.held = t;
			table.post = t.position();
			table.postYaw = t.getYRot();
			t.addTag(ZFighterPotentialRite.LED_TAG);
		}
		stand(player, table);
		if (++table.hum % HUM_EVERY == 0) {
			int note = TUNE[(table.hum / HUM_EVERY) % TUNE.length];
			if (note >= 0) {
				level.playSound(null, t.getX(), t.getEyeY(), t.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 0.55F,
					(float)Math.pow(2.0, (note - 12) / 12.0));
			}
		}
		if (table.raid == 0 && ticks >= RAIDER_AT) {
			raider(player, table);
			if (table.raid == 1) {
				return HOLD;
			}
			// (no ground behind him for a raider: the work goes on, the camera with it)
			ZFighterScenes.low(player, table.eye, t, ZFighterAndroid.OPERATION_TICKS - RAIDER_AT + 4);
		}
		if (table.raid == 1) {
			return raiding(player, table) ? SPOILED : table.raid == 1 ? HOLD : GO_ON;
		}
		if (ticks == ZFighterAndroid.OPERATION_TICKS - WHITE_TICKS / 2) {
			ZFighterScenes.white(player, WHITE_TICKS);
		}
		return GO_ON;
	}

	/** He stands over you, looking down. */
	private static void stand(ServerPlayer player, Table table) {
		LivingEntity t = table.held;
		Vec3 from = table.post.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		Vec3 dir = from.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : from.normalize();
		Vec3 spot = player.position().add(dir.scale(1.1));
		t.setPos(spot.x, player.getY(), spot.z);
		t.setDeltaMovement(Vec3.ZERO);
		face(t, player.position(), table.raid == 1 ? 0.0F : 42.0F);
	}

	/** Half way: a raider from the pods comes creeping up behind him, after his work. */
	private static void raider(ServerPlayer player, Table table) {
		ServerLevel level = player.level();
		table.raid = 2;
		LivingEntity t = table.held;
		Vec3 away = t.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
		BlockPos spot = Loaded.top(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(t.position().add(away.scale(RAIDER_FROM))));
		if (!Loaded.made(level, spot) || !level.getFluidState(spot.below()).isEmpty()) {
			return;
		}
		ZFighterRogue rogue = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (rogue == null) {
			return;
		}
		rogue.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.0F, 0.0F);
		rogue.become(ZFighterRogue.CHAMPION, Component.translatable("entity.jaymospowers.bench_raider"));
		rogue.setNoAi(true);
		rogue.addTag(RAIDER_TAG);
		if (!level.addFreshEntity(rogue)) {
			return;
		}
		rogue.setShiftKeyDown(true);
		table.raider = rogue;
		table.raid = 1;
		// he's deep in the work and hears nothing; you see the raider, and can't get up
		ZFighterScenes.glance(player, rogue);
		player.lookAt(EntityAnchorArgument.Anchor.EYES, t.getEyePosition());
		t.addTag(ZFighterWords.TAG);
		player.sendOverlayMessage(Component.translatable("rebuild.jaymospowers.raider_hint").withStyle(ChatFormatting.GRAY));
		level.playSound(null, rogue.getX(), rogue.getY(), rogue.getZ(), SoundEvents.GRAVEL_STEP, SoundSource.HOSTILE, 0.6F, 0.7F);
	}

	/** The raider creeps up; true when he gets there (the operation is spoiled). */
	private static boolean raiding(ServerPlayer player, Table table) {
		Mob r = table.raider;
		LivingEntity t = table.held;
		if (r == null || !r.isAlive() || r.level() != t.level()) {
			// (seen off by someone else)
			table.raid = 2;
			t.removeTag(ZFighterWords.TAG);
			resume(player, table);
			return false;
		}
		Vec3 to = t.position().subtract(r.position()).multiply(1.0, 0.0, 1.0);
		if (to.length() <= RAIDER_REACH) {
			// he gets there: a blow to the back of the head, a grab at the bench, and away
			table.raid = 3;
			r.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			t.push(to.normalize().x * 0.6, 0.2, to.normalize().z * 0.6);
			t.level().playSound(null, t.getX(), t.getY() + 1.0, t.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.0F, 0.9F);
			say(player, t, Component.translatable("rebuild.jaymospowers.raider.robbed"), HEARD);
			t.removeTag(ZFighterWords.TAG);
			r.setShiftKeyDown(false);
			RUNNING.add(new Running(r, t.position()));
			table.raider = null;
			return true;
		}
		Vec3 step = to.normalize().scale(RAIDER_STEP);
		face(r, t.position(), 10.0F);
		r.move(MoverType.SELF, new Vec3(step.x, -0.1, step.z));
		return false;
	}

	/**
	 * (From {@link ZFighterWords#hailed}, Jaymo's Kingdoms' hails wheel) A word to him on the table while the raider creeps
	 * up: any word at all warns him. True if it was that.
	 */
	static boolean hailed(ServerPlayer player, LivingEntity foe, String act) {
		Table table = TABLES.get(player.getUUID());
		if (table != null && table.raid == 1 && table.held == foe) {
			Mob r = table.raider;
			LivingEntity t = table.held;
			table.raid = 2;
			t.removeTag(ZFighterWords.TAG);
			face(t, r == null ? t.position() : r.position(), 0.0F);
			say(player, t, Component.translatable("rebuild.jaymospowers.raider.warned"), HEARD);
			if (r != null && r.isAlive()) {
				ServerLevel level = player.level();
				Vec3 hand = t.position().add(0.0, t.getBbHeight() * 0.6, 0.0);
				MagicFx.bolt(level, hand, r.position().add(0.0, r.getBbHeight() * 0.5, 0.0), 0.12F, COLOR, 8);
				level.playSound(null, r.getX(), r.getY(), r.getZ(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.NEUTRAL, 0.5F, 1.8F);
				Vec3 back = r.position().subtract(t.position()).multiply(1.0, 0.0, 1.0).normalize();
				r.push(back.x * 1.2, 0.4, back.z * 1.2);
				r.setShiftKeyDown(false);
				RUNNING.add(new Running(r, t.position()));
				table.raider = null;
			}
			ZFighterSagaBeats.later(30, () -> resume(player, table));
			return true;
		}
		Checkup c = CHECKUPS.get(player.getUUID());
		if (c != null && c.step == 3 && c.tinkerer == foe && !c.done) {
			c.said = player.getDisplayName().getString();
			c.done = true;
			return true;
		}
		return false;
	}

	/** Back to the work: the camera on him again for what's left. */
	private static void resume(ServerPlayer player, Table table) {
		if (TABLES.get(player.getUUID()) != table || player.isRemoved()) {
			return;
		}
		say(player, table.held, Component.translatable("rebuild.jaymospowers.raider.back"), HEARD);
		ZFighterScenes.low(player, table.eye, table.held, ZFighterAndroid.OPERATION_TICKS - RAIDER_AT + 4);
	}

	/** A tick of a raider running off; true when he's gone. */
	private static boolean flee(Running run) {
		Mob r = run.raider;
		if (!r.isAlive()) {
			return true;
		}
		Vec3 away = r.position().subtract(run.from).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
		face(r, r.position().add(away), 0.0F);
		r.move(MoverType.SELF, new Vec3(away.x * 0.3, -0.1, away.z * 0.3));
		if (--run.ticks > 0) {
			return false;
		}
		if (r.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.POOF, r.getX(), r.getY() + 1.0, r.getZ(), 10, 0.3, 0.6, 0.3, 0.02);
		}
		r.discard();
		return true;
	}

	/** (From {@link ZFighterAndroid}'s operations) The table's scene is over: done, or not. */
	static void tableEnds(ServerPlayer player, boolean done) {
		Table table = TABLES.remove(player.getUUID());
		if (table == null) {
			return;
		}
		Mob r = table.raider;
		if (r != null && r.isAlive()) {
			// (still creeping when it ended some other way: he slips off)
			r.setShiftKeyDown(false);
			RUNNING.add(new Running(r, table.held.position()));
		}
		table.held.removeTag(ZFighterWords.TAG);
		if (!done) {
			release(table);
		}
		ZFighterScenes.muffle(player, 0);
		Meditate.standUp(player);
	}

	/** He goes back to where he stood, and his post is his again. */
	private static void release(Table table) {
		LivingEntity t = table.held;
		t.removeTag(ZFighterPotentialRite.LED_TAG);
		if (t.isAlive()) {
			t.setPos(table.post.x, table.post.y, table.post.z);
			face(t, table.post.add(Vec3.directionFromRotation(0.0F, table.postYaw)), 0.0F);
		}
	}

	// ---------------------------------------------------------------- D5: rebuilt, the asks, the visit

	/** (From {@link ZFighterAndroid}'s rebuild) You stand and look at your hands; then he has you jump, hit a tree, say your name. */
	static void rebuilt(ServerPlayer player, @Nullable Entity scientist) {
		ZFighterMemory.note(player, REBUILT_AT, Long.toString(player.level().getGameTime()));
		ZFighterMemory.note(player, CHECKED, "");
		Table table = TABLES.get(player.getUUID());
		if (table != null) {
			// he steps back from the table, still close
			tableEnds(player, scientist instanceof LivingEntity alive && alive.isAlive());
			LivingEntity t = table.held;
			Vec3 back = t.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			back = back.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : back.normalize();
			t.setPos(player.getX() + back.x * 2.2, player.getY(), player.getZ() + back.z * 2.2);
			face(t, player.position(), 0.0F);
		}
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		look = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
		ZFighterScenes.look(player, player.getEyePosition().add(look.scale(0.45)).add(0.0, -1.05, 0.0), 60);
		if (!(scientist instanceof LivingEntity t) || !t.isAlive()) {
			return;
		}
		Checkup c = new Checkup(t);
		if (table != null && table.held == t) {
			c.post = table.post;
			c.postYaw = table.postYaw;
		}
		CHECKUPS.put(player.getUUID(), c);
		t.addTag(ZFighterWords.TAG);
		t.addTag(ZFighterPotentialRite.LED_TAG);
		ZFighterSagaBeats.later(30, () -> say(player, t, Component.translatable("rebuild.jaymospowers.check.hands"), HEARD));
	}

	/** The asks, one at a time: each said, waited for, and written down. */
	private static void checkups(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Checkup>> it = CHECKUPS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Checkup> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Checkup c = e.getValue();
			LivingEntity t = c.tinkerer;
			if (player == null || !t.isAlive() || t.level() != player.level() || t.distanceToSqr(player) > 24.0 * 24.0) {
				endCheckup(c);
				it.remove();
				continue;
			}
			face(t, player.position(), 0.0F);
			if (c.pause > 0) {
				if (--c.pause == 0 && c.next != null) {
					next(player, c, c.next);
					if (c.step == 1) {
						c.jumps = player.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP));
					}
					if (c.step == 2 && !treeNear(player)) {
						c.anyBlock = true;
					}
				}
				continue;
			}
			c.ticks++;
			if (c.step == 0) {
				if (c.ticks >= 90) {
					c.pause = 1;
					c.next = "jump";
				}
				continue;
			}
			if (c.step == 1 && player.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP)) > c.jumps) {
				c.done = true;
			}
			if (c.step == 2 && !c.anyBlock && c.ticks == ASK_TICKS / 2) {
				// no tree in reach, or none hit yet: anything, then
				c.anyBlock = true;
				say(player, t, Component.translatable("rebuild.jaymospowers.check.rock"), HEARD);
			}
			if (c.done || c.ticks >= ASK_TICKS) {
				String key = switch (c.step) {
					case 1 -> c.done ? "jumped" : "no";
					case 2 -> c.done ? "hit" : "no";
					default -> c.done ? "named" : "no_name";
				};
				write(player, t, c.step == 3 && c.done ? Component.translatable("rebuild.jaymospowers.check." + key, c.said == null ? "" : c.said)
					: Component.translatable("rebuild.jaymospowers.check." + key));
				if (c.step == 3) {
					ZFighterSagaBeats.later(LINE_GAP, () -> say(player, t, Component.translatable("rebuild.jaymospowers.check.done"), HEARD));
					ZFighterSagaBeats.later(LINE_GAP * 2, () -> endCheckup(c));
					it.remove();
					continue;
				}
				// a breath between writing it down and the next ask
				c.pause = 45;
				c.next = c.step == 1 ? "tree" : "name";
			}
		}
	}

	private static void next(ServerPlayer player, Checkup c, String ask) {
		c.step++;
		c.ticks = 0;
		c.done = false;
		say(player, c.tinkerer, Component.translatable("rebuild.jaymospowers.check." + ask), HEARD);
	}

	/** He writes it down. */
	private static void write(ServerPlayer player, LivingEntity t, Component line) {
		t.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		t.level().playSound(null, t.getX(), t.getY() + 1.2, t.getZ(), SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.NEUTRAL, 0.8F, 1.2F);
		t.level().playSound(null, t.getX(), t.getY() + 1.2, t.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.7F, 1.0F);
		say(player, t, line, HEARD);
	}

	/** The asks are over: he goes back to where he stood, his post his again. */
	private static void endCheckup(Checkup c) {
		LivingEntity t = c.tinkerer;
		t.removeTag(ZFighterWords.TAG);
		t.removeTag(ZFighterPotentialRite.LED_TAG);
		if (c.post != null && t.isAlive()) {
			t.setPos(c.post.x, c.post.y, c.post.z);
			face(t, c.post.add(Vec3.directionFromRotation(0.0F, c.postYaw)), 0.0F);
		}
	}

	private static boolean treeNear(ServerPlayer player) {
		BlockPos at = player.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-8, -2, -8), at.offset(8, 6, 8))) {
			if (player.level().getBlockState(p).is(BlockTags.LOGS)) {
				return true;
			}
		}
		return false;
	}

	/** Ten days on he turns up by day wherever you are, unannounced, looks you over and goes. */
	private static void visits(MinecraftServer server, long now) {
		if (now % VISIT_EVERY == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (VISITS.containsKey(player.getUUID()) || !ZFighterMemory.note(player, CHECKED).isEmpty()) {
					continue;
				}
				long at = parse(ZFighterMemory.note(player, REBUILT_AT), Long.MIN_VALUE);
				if (at == Long.MIN_VALUE || now - at < VISIT_AFTER || ZFighterAndroid.stage(player) < ZFighterAndroid.DONE) {
					continue;
				}
				ServerLevel level = player.level();
				if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD || !level.isBrightOutside() || !player.onGround()
					|| TABLES.containsKey(player.getUUID()) || CHECKUPS.containsKey(player.getUUID())) {
					continue;
				}
				visit(player);
			}
		}
		for (Iterator<Map.Entry<UUID, Visit>> it = VISITS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Visit> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Visit v = e.getValue();
			LivingEntity t = v.tinkerer;
			if (player == null || !t.isAlive() || t.level() != player.level() || ++v.ticks > VISIT_STAYS) {
				gone(t);
				it.remove();
				continue;
			}
			if (v.leaving) {
				Vec3 away = t.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
				walk(t, t.position().add(away));
				if (t.distanceTo(player) > VISIT_FROM + 6.0) {
					gone(t);
					it.remove();
				}
				continue;
			}
			if (t.distanceTo(player) > 2.0) {
				walk(t, player.position());
				continue;
			}
			face(t, player.position(), 20.0F);
		}
	}

	/** He turns up: a few steps off, behind you, and walks up. */
	private static void visit(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 behind = player.getLookAngle().multiply(-1.0, 0.0, -1.0);
		behind = behind.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : behind.normalize();
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(player.position().add(behind.scale(VISIT_FROM))));
		if (!level.getFluidState(at.below()).isEmpty() || Math.abs(at.getY() - player.getY()) > 4) {
			return;
		}
		Entity npc = ZFighterAndroid.tinkerer(level, Vec3.atBottomCenterOf(at), player.getYRot());
		if (!(npc instanceof LivingEntity t)) {
			return;
		}
		ZFighterMemory.note(player, CHECKED, "1");
		t.addTag(VISIT_TAG);
		t.addTag(ZFighterPotentialRite.LED_TAG);
		t.addTag(ZFighterAndroid.UNTIL_TAG + (level.getGameTime() + VISIT_STAYS + 200));
		Visit v = new Visit(t);
		VISITS.put(player.getUUID(), v);
		int line = player.getRandom().nextInt(3);
		ZFighterSagaBeats.later(160, () -> {
			if (VISITS.get(player.getUUID()) != v) {
				return;
			}
			say(player, t, Component.translatable("rebuild.jaymospowers.visit.hello"), HEARD);
			t.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.sendParticles(MagicFx.CRACKLE, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.3, 0.5, 0.3, 0.1);
		});
		ZFighterSagaBeats.later(160 + LINE_GAP, () -> {
			if (VISITS.get(player.getUUID()) == v) {
				write(player, t, Component.translatable("rebuild.jaymospowers.visit.look." + line));
			}
		});
		ZFighterSagaBeats.later(160 + LINE_GAP * 2, () -> {
			if (VISITS.get(player.getUUID()) == v) {
				say(player, t, Component.translatable("rebuild.jaymospowers.visit.bye"), HEARD);
				v.leaving = true;
			}
		});
	}

	private static void gone(LivingEntity t) {
		if (t.level() instanceof ServerLevel level && t.isAlive()) {
			level.sendParticles(ParticleTypes.POOF, t.getX(), t.getY() + 1.0, t.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
		}
		t.discard();
	}

	/** A step toward {@code to}, on the ground, facing the way. */
	private static void walk(LivingEntity t, Vec3 to) {
		Vec3 d = to.subtract(t.position()).multiply(1.0, 0.0, 1.0);
		if (d.lengthSqr() < 1.0E-4) {
			return;
		}
		Vec3 step = d.normalize().scale(WALK);
		face(t, to, 0.0F);
		t.move(MoverType.SELF, new Vec3(step.x, -0.1, step.z));
		if (t.horizontalCollision) {
			t.move(MoverType.SELF, new Vec3(0.0, 1.1, 0.0));
		}
	}

	// ---------------------------------------------------------------- bits

	private static void face(Entity t, Vec3 at, float pitch) {
		Vec3 to = at.subtract(t.position());
		if (to.horizontalDistanceSqr() < 1.0E-4) {
			return;
		}
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		t.setYRot(yaw);
		t.setXRot(pitch);
		if (t instanceof LivingEntity l) {
			l.setYBodyRot(yaw);
			l.setYHeadRot(yaw);
		}
	}

	/** {@code who} says {@code line} in a bubble heard {@code range} off; without one, in {@code player}'s chat. */
	private static void say(ServerPlayer player, Entity who, Component line, double range) {
		if (!ZFighterKingdoms.say(who, line, COLOR, range)) {
			player.sendSystemMessage(Component.translatable("talk.jaymospowers.zfighter.says", who.getDisplayName(), line));
		}
	}

	/** The eight-way way from {@code from} to {@code to}: n, ne, e, se, s, sw, w, nw. */
	static String compass(Vec3 from, Vec3 to) {
		double angle = Math.toDegrees(Math.atan2(to.x - from.x, -(to.z - from.z)));
		String[] ways = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
		return ways[Math.floorMod((int)Math.round(angle / 45.0), 8)];
	}

	private static long parse(String s, long otherwise) {
		try {
			return s.isEmpty() ? otherwise : Long.parseLong(s);
		} catch (NumberFormatException e) {
			return otherwise;
		}
	}
}
