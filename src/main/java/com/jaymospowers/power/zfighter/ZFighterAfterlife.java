package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.AetherBlocks;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.wind.aether.WindAether;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * (0.17.62, Andy's NOEA picks) The afterlife: a Z Fighter who dies wakes in the Other World with a halo over his head, instead of
 * waking at his bed. The Other World is a site in the pack's own Aether ({@code jaymospowers:aether}, the dimension Wind rises into),
 * a sky island of holystone far from anywhere Wind arrives ({@link #SITE_X}, {@link #SITE_Z}), not a dimension of its own.
 * Everything vanilla and the pack do about a death still happens first (the drops or the kept inventory per the gamerule, Kitchen's
 * corpse, the downed state, the wounds): the death is let through untouched, and one tick after the normal respawn he is moved here
 * ({@link #arrive}). Only a player with the Z Fighter power, only a real death (a sparring bout, a tournament, Last Stand and the
 * rest cancel theirs before this sees it), not one already at the site ({@link #inOtherWorld}), and only while
 * {@code afterlife=true} in the server properties file ({@link ZFighterRealism}).
 * <p>
 * Whoever reaches the site alive (a Wind user rising into the Aether, say) may visit: no halo, no stay timer, nobody sends him
 * back; the master, the tournament and the training bonus are open to him as to anyone.
 * <p>
 * What is there, all built by hand once ({@link #build}, no structure files, on a round platform of Aether blocks at height
 * {@link #FLOOR}, with the air above it cleared), the NPCs put back by themselves whenever a player comes near ({@link #ensureNpcs}):
 * <ul>
 * <li><b>The judge's hall</b> at the arrival point: the Judge, who says what he thinks of you.</li>
 * <li><b>The road</b>, {@link #ROAD_LENGTH} blocks of quartz south of the hall, to a pavilion where the
 * <b>master of the road</b> waits (sneak and right-click him bare-handed: one lesson a stay, as a good master's, and a bonus of
 * {@link #MASTER_TP} TP); training at the site pays {@link #TRAINING_BONUS} times over ({@link #trainingBonus}).</li>
 * <li><b>The tournament of the dead</b>, a ring east of the pavilion: ring its bell for {@link #ROUNDS} bouts against spirit
 * fighters, one after the other, each harder and each paying TP. Win all of them and the fortune teller sends you back free.</li>
 * <li><b>The fortune teller</b>, west of the pavilion, who sends you back to where you woke in the world: free after the
 * tournament, for {@link #PRICE_SILVER} silver coins or {@link #PRICE_TP} TP (sneak and right-click), or by the
 * Eternal Dragon's wish ({@link ZFighterWishes#CALL_BACK}). Nobody is stuck: after {@link #STAY_TICKS} the Other World lets go.</li>
 * </ul>
 * (0.17.108, Andy: "you respawn in the afterlife, you can only leave with one of those ways") The dead are held: a death at the
 * site wakes him there again (the same stay, the same way home), and leaving any other way (falling off the island, a pearl,
 * a power, a command) brings him straight back to the hall ({@link #hold}). Only the fortune teller, the wish and the
 * {@link #STAY_TICKS} wait let him go. A living visitor is free to come and go as before.
 * <p>
 * (0.19.33) Andy: "when respawning from heaven or leaving the aether you are given the option to start over, or reincarnate,
 * giving you access to all the different starts you may have unlocked", and "make the judge offer it in his interactions
 * menu". With Jaymo's Kingdoms, whoever is let go chooses: go back to the life he had, or be born again ({@link #reborn}: the
 * whole life story told anew, with every start he or his group has opened). The fortune teller asks once he has paid (or won);
 * paid and not yet gone, he goes free next time ({@link #PAID}). Let go by the wish or the long wait, he is asked as he wakes.
 * The Judge offers it any time during the stay, on his talk screen.
 * <p>
 * Andy: "one palace that the dead wake in and the living can only see from outside". Where Jaymo's Kingdoms has set the
 * Judge's palace down over the site ({@link #palace}), its great hall is the Other World: the Judge, the master, the ring and
 * the fortune teller stand down its length, nothing else is built, and one of the living who comes in under its roof is
 * put back outside ({@link #keepOut}). A world whose Other World was built before the palace keeps the island it has.
 */
public final class ZFighterAfterlife {
	// ---- tuning ----
	/** A death's move is dropped if the respawn comes later than this (ticks), so a revived player is not carried off by an old death. */
	static final long PENDING_TICKS = 24000L;
	/** (0.17.108) One of the dead this far below the floor (blocks) has fallen off, and is taken back to the hall. */
	static final int FALL_LIMIT = 24;
	/** How long he stays at most (ticks) before the Other World lets him go. */
	static final long STAY_TICKS = 36000L;
	/** (0.18.121) How many chunks round the way home are loaded before he is sent back (0 = that chunk only). */
	static final int HOME_RADIUS = 1;
	/**
	 * The site: the hall's middle in the Aether (blocks). Far from the lowland islands Wind arrives on (it arrives at the x and z it
	 * rose from, and nobody rises from out here).
	 */
	public static final int SITE_X = 20000;
	public static final int SITE_Z = 20000;
	/** The standing height of the site's floor (blocks of the platform are at {@code FLOOR - 1}), above the lowland islands and the broken islets. */
	static final int FLOOR = 200;
	/** The platform is an ellipse of these half-widths round this spot, in site coordinates (relative to {@link #SITE_X}, {@link #SITE_Z}). */
	static final int PLATFORM_CX = 5;
	static final int PLATFORM_CZ = 34;
	static final int PLATFORM_HX = 54;
	static final int PLATFORM_HZ = 46;
	/** How far the platform hangs below its top at the middle, and how high the air is cleared over it. */
	static final int PLATFORM_DEPTH = 6;
	/** (Tiv) A story newcomer whose arrival spot is someone else's start: spots tried for one of their own, within this share of the platform's half-widths. */
	static final int FREE_TRIES = 32;
	static final double FREE_REACH = 0.8;
	static final int CLEAR_HEIGHT = 12;
	/** Within this many blocks of the platform's middle in the Aether, you are at the Other World. */
	public static final double SITE_RADIUS = 64.0;
	/** The road: south of the hall, this long; the pavilion, ring and tent are at its end. */
	static final int ROAD_LENGTH = 40;
	static final int ROAD_HALF_WIDTH = 2;
	static final int PAVILION_Z = ROAD_LENGTH + 12;
	static final int RING_X = 32;
	static final int RING_RADIUS = 12;
	static final int TENT_X = -26;
	/** A lesson's bonus TP, and how many times over training pays in the Other World. */
	static final int MASTER_TP = 150;
	public static final float TRAINING_BONUS = 1.5F;
	/** The tournament: bouts, the TP of each (times the round), the spirit fighters' health and the damage each round adds. */
	static final int ROUNDS = 3;
	/** (0.17.169) The Heavenly Mantle's pieces (Jaymo's Kingdoms' items), one to each champion in this order. */
	static final String[] HEAVENLY = {"heavenly_helmet", "heavenly_chestplate", "heavenly_leggings", "heavenly_boots"};
	static final int ROUND_TP = 60;
	/** The palace's great hall, in site coordinates: its middle, half its length and width kept clear of the walls, and its ring. */
	static final int HALL_CX = 2, HALL_CZ = 12, HALL_HX = 20, HALL_HZ = 40, HALL_RING_X = 2, HALL_RING_Z = 49;
	/** Where the master and the fortune teller stand in the hall. */
	static final double HALL_MASTER_X = -16.5, HALL_MASTER_Z = 33.5, HALL_TELLER_X = 2.5, HALL_TELLER_Z = 67.5;
	/** Its lanterns: how far apart down the hall, and how far from its middle line (outside the ring). */
	static final int HALL_LANTERNS = 10, HALL_LANTERN_X = 18;
	/** The palace's walls, in site coordinates (west, north, east, south), and the lowest height that is still the palace. */
	static final int[] WALLS = {-133, -123, 97, 96};
	static final int WALLS_LOW = FLOOR - 60;
	/** How often (ticks) the living near the palace are looked at. */
	static final int KEEP_OUT_EVERY = 5;
	static final double SPIRIT_HEALTH = 60.0;
	static final double SPIRIT_HEALTH_PER_ROUND = 30.0;
	static final double SPIRIT_DAMAGE = 3.0;
	static final double SPIRIT_DAMAGE_PER_ROUND = 1.5;
	/** The share of a spirit fighter's health one who never trained faces (a just soul with a lent blade). */
	static final double UNTRAINED_SPIRIT = 0.6;
	/** The gauntlet is called off if the fighter wanders this far from the ring (blocks). */
	static final double RING_LEASH = 48.0;
	/** The fortune teller's price in silver coins (0.19.69: was emeralds, 1 silver = 1 old emerald). */
	static final int PRICE_SILVER = 24;
	static final int PRICE_TP = 400;
	/** Minutes the fortune teller can lend among the living, in ticks, and the mark that a wish made them last. */
	static final long BORROWED_TICKS = 12000L;
	static final long LASTING = Long.MAX_VALUE;
	/** The effects of waking up again. */
	static final int WAKE_REGEN = 200;
	static final int WAKE_RESISTANCE = 200;
	/** An NPC is put back when a player comes this near the place it belongs (blocks). */
	static final double NPC_NEAR = 64.0;
	static final String JUDGE_TAG = "jaymospowers_judge";
	static final String MASTER_TAG = "jaymospowers_afterlife_master";
	static final String TELLER_TAG = "jaymospowers_fortune_teller";
	static final String SPIRIT_TAG = "jaymospowers_spirit_fighter";

	/** Where he woke in the world before he died (the dimension and the spot), and where the fortune teller sends him. */
	public record Home(ResourceKey<Level> dimension, BlockPos pos) {
		public static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
			Level.RESOURCE_KEY_CODEC.fieldOf("dim").forGetter(Home::dimension),
			BlockPos.CODEC.fieldOf("pos").forGetter(Home::pos)
		).apply(i, Home::new));
	}

	/**
	 * The game time he arrived, while he is among the dead. Synced to everyone (the halo) and saved; (0.17.108) kept through a
	 * death there, as are the three below, so dying again among the dead doesn't free him.
	 */
	public static final AttachmentType<Long> STAY = AttachmentRegistry.create(JaymosPowers.id("zfighter_afterlife_stay"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath().syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Where he is sent back to. Saved. */
	public static final AttachmentType<Home> HOME = AttachmentRegistry.create(JaymosPowers.id("zfighter_afterlife_home"),
		builder -> builder.persistent(Home.CODEC).copyOnDeath());
	/** Whether the road's master has taught him this stay, and whether the tournament was won this stay. Saved. */
	public static final AttachmentType<Boolean> TAUGHT = AttachmentRegistry.create(JaymosPowers.id("zfighter_afterlife_taught"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	public static final AttachmentType<Boolean> CHAMPION = AttachmentRegistry.create(JaymosPowers.id("zfighter_afterlife_champion"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/** (0.19.33) He paid the fortune teller this stay but hasn't gone yet (he chose nothing): the next ask is free. Saved. */
	public static final AttachmentType<Boolean> PAID = AttachmentRegistry.create(JaymosPowers.id("zfighter_afterlife_paid"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/** Minutes the fortune teller lent him among the living: ticks left while he is alive (LASTING when a wish made them last). Saved. */
	public static final AttachmentType<Long> BORROWED = AttachmentRegistry.create(JaymosPowers.id("zfighter_afterlife_borrowed"),
		builder -> builder.persistent(Codec.LONG));
	/** On the Aether's level: whether the Judge's palace stands over the site (unset: not looked at yet). Saved. */
	public static final AttachmentType<Boolean> PALACE = AttachmentRegistry.create(JaymosPowers.id("zfighter_afterlife_palace"),
		builder -> builder.persistent(Codec.BOOL));
	/** On the Aether's level: the Other World's site has been built. Saved. */
	public static final AttachmentType<Boolean> BUILT = AttachmentRegistry.create(JaymosPowers.id("zfighter_afterlife_built"),
		builder -> builder.persistent(Codec.BOOL));

	/** A death waiting for its respawn (game time of the death), and a move waiting for next tick (the tick to do it on). */
	private static final Map<UUID, Long> PENDING = new HashMap<>();
	private static final Map<UUID, Long> ARRIVALS = new HashMap<>();
	/** (O5) Where each of those deaths happened: where they wake again when they go back. */
	private static final Map<UUID, Home> FELL = new HashMap<>();
	/** (0.19.33) Players let go by the wish or the wait, and the tick to ask them whether to be born again. */
	private static final Map<UUID, Long> WAKINGS = new HashMap<>();
	/** (0.19.33) How long after waking in the world (ticks) that is asked: past the dimension's loading screen. */
	static final long WAKE_ASK_DELAY = 40L;

	/** A tournament in progress: the round, the spirit fighter in the ring, and whether he fell. */
	private static final class Gauntlet {
		int round = 1;
		UUID foe;
		boolean down;
		/** (O4) The one in the ring is a master who taught him; where the last one fell. */
		boolean master;
		Vec3 fell = Vec3.ZERO;
	}

	private static final Map<UUID, Gauntlet> GAUNTLETS = new HashMap<>();

	/**
	 * (0.18.121, Andy: "crash on startup") A way home being opened: where he goes, and the loading of its chunks. Sending him back
	 * used to load the spot on the server thread ({@code ServerLevel.getChunk}). Where it had never been generated (a new world,
	 * a life story's way back) that stalled the whole server for most of a minute on the Deck, and every client timed out. Now
	 * the chunks are asked for with a ticket of our own and he is sent on the tick they are there ({@link #tick}).
	 */
	private record Return(ResourceKey<Level> dimension, BlockPos at, CompletableFuture<?> loading, After after) {
	}

	/** (0.19.33) What follows the way home: nothing more, he is born again, or he is asked whether to be. */
	enum After {
		AS_WAS, REBORN, ASK
	}

	private static final Map<UUID, Return> RETURNS = new HashMap<>();
	/** Holds a way home's chunks while they load: no timeout, loads, never saved (so it needs no registry entry). */
	private static final TicketType HOMEWARD = new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING);

	private ZFighterAfterlife() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				// (0.17.108) and one of the dead dying again wakes among the dead again
				// ((0.20.26) and anyone whose life ended for good, Mortality: they leave only to be born again)
				// ((0.20.94) no more: Andy wants a life that ended to go black and straight on to the new one, not by the hall,
				// where the Judge's rebirth put him back in the world still dead, in a wall, to die and come back again)
				// (and a life that ended and weighed just, Z Fighter or not; never one weighed wicked: Karma)
				if (ZFighterRealism.afterlife() && !player.isSpectator() && !com.jaymospowers.core.wounds.Mortality.isFinal(player)
					&& !com.jaymospowers.core.wounds.Karma.wicked(player) && !com.jaymospowers.core.wounds.Karma.below(player)
					&& (among(player) || com.jaymospowers.core.wounds.Karma.just(player) || !inOtherWorld(player) && Powers.has(player, ZFighterPower.INSTANCE))) {
					PENDING.put(player.getUUID(), player.level().getGameTime());
					// (O5, Andy's pick q39) they'll wake again where they fell, not where they came back to life
					BlockPos at = player.blockPosition();
					if (!inOtherWorld(player) && at.getY() > player.level().getMinY() + 1
						&& !player.level().getFluidState(at).is(net.minecraft.tags.FluidTags.LAVA)) {
						FELL.put(player.getUUID(), new Home(player.level().dimension(), at));
					}
				}
				endGauntlet(player);
			} else if (entity.entityTags().contains(SPIRIT_TAG)) {
				for (Gauntlet gauntlet : GAUNTLETS.values()) {
					if (entity.getUUID().equals(gauntlet.foe)) {
						gauntlet.down = true;
						gauntlet.fell = entity.position();
					}
				}
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			// (0.20.94) a life that ended among the dead leaves them for good: no stay to hold it there
			if (com.jaymospowers.core.wounds.Mortality.isFinal(newPlayer)) {
				newPlayer.removeAttached(STAY);
				newPlayer.removeAttached(HOME);
			}
			Long died = PENDING.remove(newPlayer.getUUID());
			if (!alive && died != null && newPlayer.level().getGameTime() - died <= PENDING_TICKS) {
				ARRIVALS.put(newPlayer.getUUID(), newPlayer.level().getGameTime() + 1L);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PENDING.clear();
			FELL.clear();
			ARRIVALS.clear();
			WAKINGS.clear();
			GAUNTLETS.clear();
			RETURNS.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(ZFighterAfterlife::tick);
		ZFighterOtherWorldBeats.init();
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			boolean judge = entity.entityTags().contains(JUDGE_TAG);
			boolean master = entity.entityTags().contains(MASTER_TAG);
			boolean teller = entity.entityTags().contains(TELLER_TAG);
			if (!judge && !master && !teller || ZFighterNpcs.viaMca(entity)) {
				// ((0.17.146) as MCA villagers, their menus lead to their talk: talk)
				return InteractionResult.PASS;
			}
			if (!level.isClientSide() && player instanceof ServerPlayer server) {
				if (judge) {
					judge(server, entity);
				} else if (master) {
					teach(server, entity);
				} else {
					tell(server, entity);
				}
			}
			return InteractionResult.SUCCESS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !inSite(level, hit.getBlockPos().getX(), hit.getBlockPos().getZ())
				|| !level.getBlockState(hit.getBlockPos()).is(Blocks.BELL)) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide() && player instanceof ServerPlayer server) {
				ring(server, hit.getBlockPos());
			}
			return InteractionResult.SUCCESS;
		});
	}

	// ---------------------------------------------------------------- the dying

	/** Whether the Other World takes the dead on this server: {@code afterlife} is on and the Aether is there. */
	public static boolean open(MinecraftServer server) {
		return ZFighterRealism.afterlife() && server.getLevel(WindAether.AETHER) != null;
	}

	/** Training at the Other World pays this many times over (1 anywhere else). */
	public static float trainingBonus(ServerPlayer player) {
		return inOtherWorld(player) ? TRAINING_BONUS : 1.0F;
	}

	/** Whether (x, z) in this level is within {@link #SITE_RADIUS} of the site, in the Aether. */
	public static boolean inSite(Level level, double x, double z) {
		if (level.dimension() != WindAether.AETHER) {
			return false;
		}
		if (Math.abs(x - SITE_X) > SITE_RADIUS * 2 || Math.abs(z - SITE_Z) > SITE_RADIUS * 2) {
			return false;
		}
		boolean palace = level instanceof ServerLevel world && palace(world);
		double dx = x - (SITE_X + (palace ? HALL_CX : PLATFORM_CX));
		double dz = z - (SITE_Z + (palace ? HALL_CZ : PLATFORM_CZ));
		return dx * dx + dz * dz <= SITE_RADIUS * SITE_RADIUS;
	}

	/**
	 * Whether the Judge's palace (Jaymo's Kingdoms' structure) stands over the site. Looked at once, when the dead or the
	 * living first come near, and kept: the island built by hand before there was a palace stays as it is.
	 */
	static boolean palace(ServerLevel aether) {
		Boolean known = aether.getAttached(PALACE);
		if (known != null) {
			return known;
		}
		boolean there = false;
		if (!Boolean.TRUE.equals(aether.getAttached(BUILT))) {
			var structure = aether.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
				.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskingdoms", "quartz_palace"));
			there = structure.isPresent()
				&& aether.structureManager().getStructureAt(new BlockPos(SITE_X, FLOOR, SITE_Z), structure.get()).isValid();
		}
		aether.setAttached(PALACE, there);
		return there;
	}

	/** Where each of the living was last seen out of doors by the palace. */
	private static final Map<UUID, Vec3> OUTSIDE = new HashMap<>();

	/** The palace is for the dead: one of the living under its roof is put back where they last stood outside it. */
	private static void keepOut(ServerLevel aether) {
		for (ServerPlayer player : aether.players()) {
			double x = player.getX() - SITE_X, z = player.getZ() - SITE_Z;
			if (x < WALLS[0] - 32 || x > WALLS[2] + 32 || z < WALLS[1] - 32 || z > WALLS[3] + 32 || !palace(aether)) {
				OUTSIDE.remove(player.getUUID());
				continue;
			}
			if (among(player) || player.isCreative() || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			boolean under = x > WALLS[0] && x < WALLS[2] && z > WALLS[1] && z < WALLS[3] && player.getY() > WALLS_LOW
				&& player.getY() < aether.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()) - 1;
			if (!under) {
				OUTSIDE.put(player.getUUID(), player.position());
				continue;
			}
			Vec3 out = OUTSIDE.get(player.getUUID());
			if (out == null) {
				// (come in some way that never passed the walls: set down on the roof over the great hall)
				int hx = SITE_X + HALL_CX, hz = SITE_Z + HALL_CZ;
				out = new Vec3(hx + 0.5, aether.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hx, hz), hz + 0.5);
			}
			player.stopRiding();
			player.teleportTo(aether, out.x, out.y, out.z, Set.of(), player.getYRot(), player.getXRot(), true);
			player.resetFallDistance();
			player.setDeltaMovement(Vec3.ZERO);
			aether.playSound(null, out.x, out.y, out.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.6F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_not_yet").withStyle(ChatFormatting.AQUA));
		}
	}

	/** Whether this entity is at the Other World: within {@link #SITE_RADIUS} of the site in the Aether. */
	public static boolean inOtherWorld(Entity entity) {
		return inSite(entity.level(), entity.getX(), entity.getZ());
	}

	public static boolean among(net.minecraft.world.entity.player.Player player) {
		return player.hasAttached(STAY);
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (!RETURNS.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Return>> it = RETURNS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Return> entry = it.next();
				Return ret = entry.getValue();
				if (!ret.loading().isDone()) {
					continue;
				}
				it.remove();
				ServerLevel to = server.getLevel(ret.dimension());
				if (to == null) {
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				if (player != null && player.isAlive() && among(player)) {
					wake(player, to, ret.at(), ret.after());
				}
				// (after the move his own tickets hold the chunks; if he left, they're on disk for his next turn)
				to.getChunkSource().removeTicketWithRadius(HOMEWARD, ChunkPos.containing(ret.at()), HOME_RADIUS);
			}
		}
		if (!ARRIVALS.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Long>> it = ARRIVALS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Long> entry = it.next();
				if (entry.getValue() > now) {
					continue;
				}
				it.remove();
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				if (player != null && player.isAlive() && !inOtherWorld(player)) {
					arrive(server, player);
				}
			}
		}
		if (!WAKINGS.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Long>> it = WAKINGS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Long> entry = it.next();
				if (entry.getValue() > now) {
					continue;
				}
				it.remove();
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				if (player != null) {
					askNow(player);
				}
			}
		}
		if (now % KEEP_OUT_EVERY == 0) {
			ServerLevel aether = server.getLevel(WindAether.AETHER);
			if (aether != null) {
				keepOut(aether);
			}
		}
		if (now % 20 != 0) {
			return;
		}
		for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
			Long since = player.getAttached(STAY);
			if (since == null || RETURNS.containsKey(player.getUUID())) {
				continue;
			}
			if (now - since >= STAY_TICKS && com.jaymospowers.core.wounds.Karma.just(player) && !Boolean.TRUE.equals(player.getAttached(CHAMPION))) {
				// a just one who hasn't won by the time the Other World lets go: the life is over after all
				com.jaymospowers.core.wounds.Karma.letGo(player);
				returnHome(player, After.AS_WAS);
			} else if (now - since >= STAY_TICKS) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_let_go").withStyle(ChatFormatting.AQUA));
				returnHome(player, After.ASK);
			} else if (player.isAlive() && !ARRIVALS.containsKey(player.getUUID()) && (!inOtherWorld(player) || player.getY() < FLOOR - FALL_LIMIT)) {
				hold(server, player);
			}
		}
		// borrowed time lent by the fortune teller burns a minute a minute, twice as fast in a form, till it is up
		if (now % 20 == 0) {
			for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
				Long owed = player.getAttached(BORROWED);
				if (owed == null || owed <= 0 || owed == LASTING || among(player)) {
					continue;
				}
				ZFighterPower.Live live = ZFighterPower.live(player);
				long left = owed - (live != null && live.form != 0 ? 2 : 1);
				if (left <= 0) {
					player.removeAttached(BORROWED);
					player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_borrowed_up")
						.withStyle(ChatFormatting.AQUA));
				} else {
					player.setAttached(BORROWED, left);
				}
			}
		}
		ServerLevel world = server.getLevel(WindAether.AETHER);
		if (world == null) {
			return;
		}
		boolean visited = false;
		for (ServerPlayer player : world.players()) {
			if (inOtherWorld(player)) {
				visited = true;
				break;
			}
		}
		if (visited && Boolean.TRUE.equals(world.getAttached(BUILT))) {
			ensureNpcs(world);
		}
		if (!GAUNTLETS.isEmpty()) {
			gauntlets(server, world);
		}
	}

	/**
	 * (0.17.108) One of the dead got away some other way than the three (fell off the island, a pearl, a power, a command): the
	 * Other World takes him straight back to the hall.
	 */
	private static void hold(MinecraftServer server, ServerPlayer player) {
		ServerLevel world = server.getLevel(WindAether.AETHER);
		if (world == null) {
			return;
		}
		endGauntlet(player);
		double ax = SITE_X + 0.5;
		double az = SITE_Z + 5.5;
		player.teleportTo(world, ax, FLOOR, az, Set.of(), 180.0F, 0.0F, true);
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		world.sendParticles(MagicFx.LIGHT, ax, FLOOR + 1.0, az, 20, 0.4, 0.8, 0.4, 0.05);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_held").withStyle(ChatFormatting.AQUA));
	}

	/** He wakes among the dead: the site is built if it has not been, he is moved there with his halo. */
	private static void arrive(MinecraftServer server, ServerPlayer player) {
		ServerLevel world = server.getLevel(WindAether.AETHER);
		if (world == null) {
			return;
		}
		if (!Boolean.TRUE.equals(world.getAttached(BUILT))) {
			build(world);
			world.setAttached(BUILT, true);
		}
		// (0.17.108) dying again among the dead keeps the stay he had (its clock, his way home, what he won)
		boolean weighed = com.jaymospowers.core.wounds.Karma.just(player), first = !among(player);
		Home fell = FELL.remove(player.getUUID());
		if (!among(player)) {
			player.setAttached(HOME, fell != null ? fell : new Home(player.level().dimension(), player.blockPosition()));
			player.setAttached(STAY, player.level().getGameTime());
			player.removeAttached(TAUGHT);
			player.removeAttached(CHAMPION);
			player.removeAttached(PAID);
		}
		double ax = SITE_X + 0.5;
		double az = SITE_Z + 5.5;
		player.teleportTo(world, ax, FLOOR, az, Set.of(), 180.0F, 0.0F, true);
		player.setHealth(player.getMaxHealth());
		player.getFoodData().setFoodLevel(20);
		world.sendParticles(MagicFx.LIGHT, ax, FLOOR + 1.0, az, 40, 0.4, 0.8, 0.4, 0.05);
		world.playSound(null, ax, FLOOR, az, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.7F);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_wake" + (palace(world) ? "_palace" : "")).withStyle(ChatFormatting.AQUA));
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_halo" + (palace(world) ? "_palace" : "")).withStyle(ChatFormatting.AQUA));
		if (weighed && first) {
			// a life that ended and weighed just: told what it takes, and one who never trained is lent a blade for the ring
			player.sendSystemMessage(Component.translatable("message.jaymospowers.karma.just_wake").withStyle(ChatFormatting.GOLD));
			if (!Powers.has(player, ZFighterPower.INSTANCE)) {
				ItemStack blade = new ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
				blade.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.translatable("item.jaymospowers.karma.lent_blade"));
				if (player.getInventory().add(blade)) {
					player.sendSystemMessage(Component.translatable("message.jaymospowers.karma.lent").withStyle(ChatFormatting.GRAY));
				}
			}
		}
		ZFighterOtherWorldBeats.arrived(player, first);
	}

	/**
	 * (0.17.198) A life story's "back from the afterlife" start (Jaymo's Kingdoms, through {@link ZFighterStarts}): the newcomer
	 * wakes among the dead with a halo, as one who died does, and is let go by the same ways (the fortune teller, the wish, the
	 * long wait); {@code home} is where they come back to among the living. False if the Aether isn't there.
	 */
	static boolean strand(ServerPlayer player, ServerLevel homeLevel, BlockPos home) {
		return strand(player, homeLevel, home, (level, at) -> true);
	}

	/**
	 * The same, (Tiv: every player's start their own) waking on a spot of the platform {@code free} says is nobody else's
	 * start, if there is one ({@link #FREE_TRIES} looked at); else where the dead arrive.
	 */
	static boolean strand(ServerPlayer player, ServerLevel homeLevel, BlockPos home, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		MinecraftServer server = player.level().getServer();
		if (server.getLevel(WindAether.AETHER) == null) {
			return false;
		}
		player.setAttached(HOME, new Home(homeLevel.dimension(), home));
		player.setAttached(STAY, player.level().getGameTime());
		player.removeAttached(TAUGHT);
		player.removeAttached(CHAMPION);
		player.removeAttached(PAID);
		// (Z Fighter beat sheet Y6) the Judge greets them by name as they wake; and someone in the town nearest where they'll
		// come back mourned them (Jaymo's Kingdoms' Mourners)
		ZFighterOtherWorldBeats.starting(player);
		com.jaymospowers.compat.KingdomsCompat.call("Mourners", "mourn", new Class<?>[] {ServerPlayer.class, BlockPos.class}, null, player, home);
		arrive(server, player);
		ServerLevel world = server.getLevel(WindAether.AETHER);
		if (world != null && player.level() == world && !free.test(world, player.blockPosition())) {
			net.minecraft.util.RandomSource random = player.getRandom();
			for (int i = 0; i < FREE_TRIES; i++) {
				// a spot inside the platform's ellipse (or down the palace's hall), on its floor with room to stand
				boolean palace = palace(world);
				double angle = random.nextDouble() * Math.PI * 2.0, r = Math.sqrt(random.nextDouble()) * FREE_REACH;
				int x = SITE_X + (palace ? HALL_CX : PLATFORM_CX) + Mth.floor(Math.cos(angle) * (palace ? HALL_HX : PLATFORM_HX) * r),
					z = SITE_Z + (palace ? HALL_CZ : PLATFORM_CZ) + Mth.floor(Math.sin(angle) * (palace ? HALL_HZ : PLATFORM_HZ) * r);
				BlockPos at = new BlockPos(x, FLOOR, z);
				if (free.test(world, at) && world.getBlockState(at.below()).isFaceSturdy(world, at.below(), net.minecraft.core.Direction.UP)
					&& world.getBlockState(at).isAir() && world.getBlockState(at.above()).isAir()) {
					player.teleportTo(world, x + 0.5, FLOOR, z + 0.5, Set.of(), player.getYRot(), 0.0F, true);
					break;
				}
			}
		}
		return inOtherWorld(player);
	}

	/**
	 * Back among the living: to where he woke in the world, whole, the halo gone. (0.18.121) If the spot isn't loaded he waits
	 * among the dead while it loads ({@link Return}) and goes on the tick it is there; a second call while it loads does nothing.
	 */
	static void returnHome(ServerPlayer player) {
		returnHome(player, After.AS_WAS);
	}

	/** (0.19.33) {@code after}: what follows once he wakes in the world (born again, or asked whether to be). */
	private static void returnHome(ServerPlayer player, After after) {
		endGauntlet(player);
		MinecraftServer server = player.level().getServer();
		Home home = player.getAttached(HOME);
		ServerLevel to = home == null ? null : server.getLevel(home.dimension());
		BlockPos at;
		if (to == null || inSite(to, home.pos().getX(), home.pos().getZ())) {
			to = server.overworld();
			at = home != null && home.dimension() == to.dimension() ? home.pos() : to.getRespawnData().pos();
		} else {
			at = home.pos();
		}
		ChunkPos chunk = ChunkPos.containing(at);
		if (to.getChunkSource().getChunkNow(chunk.x(), chunk.z()) != null) {
			wake(player, to, at, after);
			return;
		}
		if (RETURNS.containsKey(player.getUUID())) {
			return;
		}
		CompletableFuture<?> loading = to.getChunkSource().addTicketAndLoadWithRadius(HOMEWARD, chunk, HOME_RADIUS);
		RETURNS.put(player.getUUID(), new Return(to.dimension(), at, loading, after));
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_opening").withStyle(ChatFormatting.AQUA));
	}

	/** The move itself, once the spot is loaded (the sync load stays for an odd failed load: the old way, a stall at worst). */
	private static void wake(ServerPlayer player, ServerLevel to, BlockPos at, After after) {
		to.getChunk(at);
		// (0.20.94) Andy: "reincarnating just spawned me in a wall": never into anything solid
		at = com.jaymospowers.core.wounds.Mortality.safe(to, at);
		com.jaymospowers.core.wounds.Karma.returned(player);
		player.removeAttached(STAY);
		player.removeAttached(TAUGHT);
		player.removeAttached(CHAMPION);
		player.removeAttached(PAID);
		player.teleportTo(to, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), player.getYRot(), 0.0F, true);
		player.setHealth(player.getMaxHealth());
		player.getFoodData().setFoodLevel(20);
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, WAKE_REGEN, 1));
		player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, WAKE_RESISTANCE, 1));
		to.sendParticles(MagicFx.LIGHT, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 40, 0.4, 0.8, 0.4, 0.05);
		to.playSound(null, at, SoundEvents.PLAYER_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.4F);
		// (0.19.33) born again: Kingdoms tells the life story anew (back as he was if it can't)
		if (com.jaymospowers.core.wounds.Mortality.isFinal(player)) {
			// ((0.20.26) the end of a life: Mortality tells the story anew once he stands in the world)
			return;
		}
		if (after != After.REBORN || !ZFighterKingdoms.reincarnate(player)) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_back").withStyle(ChatFormatting.GREEN));
			// (O5) the waking shot where they fell, and those near who knew them
			ZFighterOtherWorldBeats.woke(player);
		}
		if (after == After.ASK) {
			askOnWaking(player);
		}
	}

	// ---------------------------------------------------------------- born again (0.19.33)

	/** Whether {@code player} may be asked to be born again: Kingdoms' life story, and the talk screen, on his side. */
	static boolean mayBeReborn(ServerPlayer player) {
		// ((0.20.26) one whose life ended isn't asked: they will be, Mortality.endLife, the moment they're let go)
		return ZFighterNpcs.canAsk() && ZFighterKingdoms.canReincarnate(player) && !com.jaymospowers.core.wounds.Mortality.isFinal(player);
	}

	/**
	 * (0.20.26) Born again through Kingdoms' life story, told anew with every start unlocked (for Mortality's end of a life).
	 * False if it can't be (no Kingdoms, or its story screen).
	 */
	public static boolean bornAgain(ServerPlayer player) {
		return ZFighterKingdoms.reincarnate(player);
	}

	/** (0.20.94) Whether {@code player} is still making their character (Kingdoms' story, MCA's creator, heritage, class). */
	public static boolean making(ServerPlayer player) {
		return ZFighterKingdoms.making(player);
	}

	/** Whether {@code player} can be told the life story anew (Kingdoms there, its story screen on their client). */
	public static boolean storyAhead(ServerPlayer player) {
		return ZFighterKingdoms.canReincarnate(player);
	}

	/** (0.20.83) Born again from nothing (Mortality's end of a life): MCA's creator too, then the whole life story. */
	public static boolean bornAnew(ServerPlayer player) {
		return ZFighterKingdoms.reincarnateAnew(player);
	}

	/**
	 * He chose to be born again: among the dead, he is let go and, once he wakes in the world, Kingdoms tells his life story
	 * anew ({@link #wake}); already back among the living, it is told now.
	 */
	static void reborn(ServerPlayer player) {
		if (among(player)) {
			returnHome(player, After.REBORN);
		} else if (!ZFighterKingdoms.reincarnate(player)) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_back").withStyle(ChatFormatting.GREEN));
		}
	}

	/**
	 * He is free to go (paid, or the tournament won): {@code by} (the fortune teller) asks whether he goes back as he was or is
	 * born again, after {@code intro} (what she said first, or null). Without the choice he simply goes back. Shutting the
	 * screen keeps him here, free to go the next time he asks.
	 */
	private static void leave(ServerPlayer player, @org.jspecify.annotations.Nullable LivingEntity by, @org.jspecify.annotations.Nullable Component intro) {
		// (O5) her reading hints at a saga not yet begun
		intro = ZFighterOtherWorldBeats.hint(player, intro);
		if (by == null || !mayBeReborn(player)) {
			if (intro != null) {
				player.sendSystemMessage(intro);
			}
			returnHome(player);
			return;
		}
		player.setAttached(PAID, true);
		Component ask = Component.translatable("talk.jaymospowers.afterlife.leave");
		ZFighterNpcs.ask(player, by, intro == null ? ask : Component.empty().append(intro).append("\n").append(ask), List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.afterlife.leave_same", true, () -> {
				if (among(player)) {
					returnHome(player);
				}
			}),
			ZFighterNpcs.Option.of("talk.jaymospowers.afterlife.leave_reborn", true, () -> {
				if (among(player)) {
					reborn(player);
				}
			})));
	}

	/**
	 * Let go by the wish or the long wait, back in the world: he is asked, a little after waking ({@link #WAKE_ASK_DELAY},
	 * past the dimension's loading screen), whether to be born again.
	 */
	private static void askOnWaking(ServerPlayer player) {
		if (mayBeReborn(player)) {
			WAKINGS.put(player.getUUID(), player.level().getServer().overworld().getGameTime() + WAKE_ASK_DELAY);
		}
	}

	private static void askNow(ServerPlayer player) {
		if (!mayBeReborn(player) || !player.isAlive() || among(player)) {
			return;
		}
		ZFighterNpcs.ask(player, player, Component.translatable("talk.jaymospowers.afterlife.waking"), List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.afterlife.waking_same", true, () -> {
			}),
			ZFighterNpcs.Option.of("talk.jaymospowers.afterlife.leave_reborn", true, () -> reborn(player))));
	}

	/** The Eternal Dragon's wish ({@link ZFighterWishes#CALL_BACK}): everyone among the dead is called back. False if none was. */
	static boolean callBack(ServerPlayer wisher) {
		boolean any = false;
		for (ServerPlayer player : new ArrayList<>(wisher.level().getServer().getPlayerList().getPlayers())) {
			if (among(player)) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_called", wisher.getDisplayName())
					.withStyle(ChatFormatting.GREEN));
				returnHome(player, After.ASK);
				any = true;
			}
		}
		if (!any) {
			wisher.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_wish_no_dead").withStyle(ChatFormatting.GRAY));
		}
		return any;
	}

	// ---------------------------------------------------------------- the people

	private static void judge(ServerPlayer player, net.minecraft.world.entity.Entity judge) {
		int line = 1 + player.getRandom().nextInt(3);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_judge_" + line, judge.getDisplayName())
			.withStyle(ChatFormatting.AQUA));
	}

	/** The road's master: one lesson a stay (a good master's), and a bonus of TP. */
	private static void teach(ServerPlayer player, net.minecraft.world.entity.Entity master) {
		teach(player, master, false);
	}

	/** (0.17.146) {@code asked}: asked for on his talk screen (no sneaking up to him). */
	private static void teach(ServerPlayer player, net.minecraft.world.entity.Entity master, boolean asked) {
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_master_no_spark", master.getDisplayName())
				.withStyle(ChatFormatting.AQUA));
			return;
		}
		if (!asked && (!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty())) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_master_hint", master.getDisplayName())
				.withStyle(ChatFormatting.AQUA));
			return;
		}
		if (Boolean.TRUE.equals(player.getAttached(TAUGHT)) && !player.isCreative()) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_master_again", master.getDisplayName())
				.withStyle(ChatFormatting.AQUA));
			return;
		}
		player.setAttached(TAUGHT, true);
		Component lesson = ZFighterMasters.lesson(player, false);
		ZFighterTraining.grant(player, ZFighterMasters.LESSON_TP + MASTER_TP);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_master_teaches", master.getDisplayName(), lesson,
			ZFighterMasters.LESSON_TP + MASTER_TP).withStyle(ChatFormatting.AQUA));
		ServerLevel level = player.level();
		level.sendParticles(MagicFx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.0F);
	}

	/** The fortune teller: free after the tournament, or sneak and right-click to pay (silver coins first, else TP). */
	private static void tell(ServerPlayer player, net.minecraft.world.entity.Entity teller) {
		if (!among(player)) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_teller_alive", teller.getDisplayName())
				.withStyle(ChatFormatting.LIGHT_PURPLE));
			return;
		}
		if (Boolean.TRUE.equals(player.getAttached(CHAMPION)) || Boolean.TRUE.equals(player.getAttached(PAID))) {
			boolean champion = Boolean.TRUE.equals(player.getAttached(CHAMPION));
			leave(player, teller instanceof LivingEntity l ? l : null, Component.translatable(champion ? "message.jaymospowers.zfighter_afterlife_teller_champion"
				: "message.jaymospowers.zfighter_afterlife_teller_paid", teller.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
			return;
		}
		if (com.jaymospowers.core.wounds.Karma.just(player)) {
			// weighed just: no coin moves it, only the ring
			player.sendSystemMessage(Component.translatable("message.jaymospowers.karma.teller_no_coin", teller.getDisplayName())
				.withStyle(ChatFormatting.LIGHT_PURPLE));
			return;
		}
		if (!player.isShiftKeyDown()) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_teller_offer", teller.getDisplayName(),
				KingdomsMoney.text(player, KingdomsMoney.worth(PRICE_SILVER)), PRICE_TP).withStyle(ChatFormatting.LIGHT_PURPLE));
			return;
		}
		// (0.20.0) the silver comes from anywhere you carry it (coins, purses, bundles), no longer only the held stack
		if (!KingdomsMoney.charge(player, KingdomsMoney.worth(PRICE_SILVER))) {
			ZFighterTraining.Data data = ZFighterTraining.of(player);
			if (data.tp() < PRICE_TP) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_teller_poor", teller.getDisplayName(),
					KingdomsMoney.text(player, KingdomsMoney.worth(PRICE_SILVER)), PRICE_TP).withStyle(ChatFormatting.LIGHT_PURPLE));
				return;
			}
			player.setAttached(ZFighterTraining.DATA, data.withTp(data.tp() - PRICE_TP));
		}
		leave(player, teller instanceof LivingEntity l ? l : null, Component.translatable("message.jaymospowers.zfighter_afterlife_teller_paid",
			teller.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
	}

/**
 * The fortune teller lends him minutes among the living: he pays like a return (silver from anywhere he carries it,
 * else TP), goes back where he woke, and the minutes burn down - twice as fast while he is in a form.
 */
private static void borrow(ServerPlayer player, LivingEntity teller, Runnable back) {
	if (!among(player) || com.jaymospowers.core.wounds.Karma.just(player)) {
		return;
	}
	Runnable lend = () -> {
		boolean emeralds = KingdomsMoney.canPay(player, KingdomsMoney.worth(PRICE_SILVER));
		if (!emeralds) {
			ZFighterTraining.Data data = ZFighterTraining.of(player);
			if (data.tp() < PRICE_TP) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_teller_poor",
					teller.getDisplayName(), KingdomsMoney.text(player, KingdomsMoney.worth(PRICE_SILVER)), PRICE_TP)
					.withStyle(ChatFormatting.LIGHT_PURPLE));
				return;
			}
			player.setAttached(ZFighterTraining.DATA, data.withTp(data.tp() - PRICE_TP));
		} else {
			KingdomsMoney.charge(player, KingdomsMoney.worth(PRICE_SILVER));
		}
		player.setAttached(BORROWED, BORROWED_TICKS);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_borrowed", BORROWED_TICKS / 1200)
			.withStyle(ChatFormatting.LIGHT_PURPLE));
		returnHome(player);
	};
	ZFighterNpcs.ask(player, teller, Component.translatable("talk.jaymospowers.teller.borrow_ask",
		teller.getDisplayName(), BORROWED_TICKS / 1200, PRICE_SILVER, PRICE_TP),
		List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.teller.borrow_yes", true, lend),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
}

// ---------------------------------------------------------------- talking (0.17.146)

	/**
	 * The Judge's choices, with one more for one of the dead whose page weighed just (Andy: "some live there perpetually
	 * after reaching the otherworld with righteous karma, and choosing to stay there at the judge"): to stay.
	 */
	private static List<ZFighterNpcs.Option> judgeOptions(ServerPlayer player, LivingEntity npc, Runnable back, List<ZFighterNpcs.Option> usual) {
		if (!among(player) || !com.jaymospowers.core.wounds.Karma.just(player)) {
			return usual;
		}
		List<ZFighterNpcs.Option> all = new ArrayList<>(usual);
		all.add(ZFighterNpcs.Option.of("talk.jaymospowers.judge.stay", true, () -> ZFighterNpcs.ask(player, npc,
			Component.translatable("talk.jaymospowers.judge.stay_ask"), List.of(
				ZFighterNpcs.Option.of("talk.jaymospowers.judge.stay_yes", true, () -> stay(player, npc)),
				ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
		return all;
	}

	/**
	 * A just one stays for good: no longer one of the dead (nothing holds them at the hall, nothing sends them home, the
	 * tournament is over for them), the weighing settled with the page as it is. They keep their own heritage (Andy: "they just
	 * get the buffs and the halo, no change in heritage otherwise") and carry the Divine-born's ring, their buffs (Kingdoms)
	 * and {@link com.jaymospowers.divine.DivineSense} on top of it. They walk the Aether freely.
	 */
	private static void stay(ServerPlayer player, LivingEntity npc) {
		if (!among(player) || !com.jaymospowers.core.wounds.Karma.just(player)) {
			return;
		}
		endGauntlet(player);
		RETURNS.remove(player.getUUID());
		player.removeAttached(STAY);
		player.removeAttached(HOME);
		player.removeAttached(TAUGHT);
		player.removeAttached(CHAMPION);
		player.removeAttached(PAID);
		com.jaymospowers.core.wounds.Karma.stayed(player);
		com.jaymospowers.divine.DivineSense.stay(player);
		ZFighterKingdoms.stayed(player);
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1.4F);
		com.jaymospowers.core.fx.MagicFx.blast(level, player.getX(), player.getY() + 1.0, player.getZ(), 1.2F, com.jaymospowers.divine.DivineSense.LIGHT);
		com.jaymospowers.core.fx.MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 3.0F, com.jaymospowers.divine.DivineSense.LIGHT);
		ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.judge.stay_done"), List.of());
	}

	/** A character of the Other World's talk (MCA's "Talk about work"): the Judge, the road's master, the fortune teller. */
	static void talk(ServerPlayer player, LivingEntity npc, String tag) {
		Runnable back = () -> talk(player, npc, tag);
		switch (tag) {
			case JUDGE_TAG -> ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.judge.greet"), judgeOptions(player, npc, back, List.of(
				ZFighterNpcs.Option.of("talk.jaymospowers.judge.ask", true, () -> ZFighterNpcs.reply(player, npc, () -> judge(player, npc), back)),
				ZFighterNpcs.Option.of("talk.jaymospowers.judge.ring", true, () -> ZFighterNpcs.ask(player, npc,
					Component.translatable(Boolean.TRUE.equals(player.getAttached(CHAMPION)) ? "talk.jaymospowers.judge.ring_won" : "talk.jaymospowers.judge.ring_how", ROUNDS),
					List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))),
				// how their page reads (Karma): in his words, never a number
				ZFighterNpcs.Option.of("talk.jaymospowers.judge.weigh", true, () -> {
					com.jaymospowers.core.PackAdvancements.deed(player, "weighed");
					ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.judge.weigh_" + com.jaymospowers.core.wounds.Karma.band(player)),
						List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}),
				// (0.19.33) Andy: "make the judge offer it in his interactions menu": one of the dead may ask to be born again
				// (0.20.78) Andy: "you should always be able to reset your character at the Judge, the option shouldnt be greyed":
				// never greyed, for the dead and for a living visitor alike (born again on the spot)
				ZFighterNpcs.Option.of("talk.jaymospowers.judge.reborn", true, () -> ZFighterNpcs.ask(player, npc,
					Component.translatable("talk.jaymospowers.judge.reborn_ask"), List.of(
						ZFighterNpcs.Option.of("talk.jaymospowers.judge.reborn_yes", true, () -> reborn(player)),
						ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))))));
			case MASTER_TAG -> {
				boolean taught = Boolean.TRUE.equals(player.getAttached(TAUGHT)) && !player.isCreative();
				ZFighterNpcs.ask(player, npc, Component.translatable(taught ? "talk.jaymospowers.road_master.greet_taught" : "talk.jaymospowers.road_master.greet"),
					List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.lesson", !taught && Powers.has(player, ZFighterPower.INSTANCE),
						() -> ZFighterNpcs.reply(player, npc, () -> teach(player, npc, true), back)),
						// (O3, Andy's pick q37) who he was: the Frostborn who sealed the Stormborn Tomb
						ZFighterNpcs.Option.of("talk.jaymospowers.road_master.ask_tomb", true, () -> tomb(player, npc, 0, back))));
			}
			default -> {
				boolean free = Boolean.TRUE.equals(player.getAttached(CHAMPION)) || Boolean.TRUE.equals(player.getAttached(PAID));
				if (!among(player) || free) {
					// (0.19.33) free to go: she asks how (as he was, or born again), unless only the old way is there
					ZFighterNpcs.ask(player, npc, Component.translatable(!among(player) ? "talk.jaymospowers.teller.alive"
						: Boolean.TRUE.equals(player.getAttached(CHAMPION)) ? "talk.jaymospowers.teller.champion" : "talk.jaymospowers.teller.paid"),
						among(player) ? List.of(ZFighterNpcs.Option.of("talk.jaymospowers.teller.go", true, () -> {
							if (mayBeReborn(player)) {
								leave(player, npc, null);
							} else {
								ZFighterNpcs.reply(player, npc, () -> tell(player, npc), back);
							}
						})) : List.of());
					return;
				}
				if (com.jaymospowers.core.wounds.Karma.just(player)) {
					ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.teller.weighed"), List.of());
					return;
				}
				boolean emeralds = KingdomsMoney.canPay(player, KingdomsMoney.worth(PRICE_SILVER));
				boolean tp = ZFighterTraining.of(player).tp() >= PRICE_TP;
				// she can lend minutes among the living, too: he pays like a return and goes back with them
				boolean canBorrow = among(player) && !Boolean.TRUE.equals(player.getAttached(CHAMPION)) && !Boolean.TRUE.equals(player.getAttached(PAID));
				List<ZFighterNpcs.Option> options = new ArrayList<>();
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.teller.pay_emeralds", emeralds, () -> paid(player, npc, true, back), KingdomsMoney.text(player, KingdomsMoney.worth(PRICE_SILVER))));
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.teller.pay_tp", tp, () -> paid(player, npc, false, back), PRICE_TP));
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.teller.borrow", canBorrow, () -> borrow(player, npc, back)));
				ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.teller.greet", KingdomsMoney.text(player, KingdomsMoney.worth(PRICE_SILVER)), PRICE_TP), options);
			}
		}
	}

	/** (O3) The road's master tells of the sealing, a part at a time ({@code part}, 0 to 2), and of the seal that broke. */
	private static void tomb(ServerPlayer player, LivingEntity master, int part, Runnable back) {
		List<ZFighterNpcs.Option> options = part < 2
			? List.of(ZFighterNpcs.Option.of("talk.jaymospowers.road_master.tomb_more", true, () -> tomb(player, master, part + 1, back)),
				ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back))
			: List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back));
		ZFighterNpcs.ask(player, master, Component.translatable("talk.jaymospowers.road_master.tomb_" + part), options);
	}

	/** (0.17.146) Paid from the talk screen: {@link #PRICE_SILVER} silver from anywhere you carry it, or {@link #PRICE_TP} TP. */
	private static void pay(ServerPlayer player, LivingEntity teller, boolean emeralds) {
		if (!among(player) || com.jaymospowers.core.wounds.Karma.just(player)) {
			return;
		}
		if (emeralds) {
			if (!KingdomsMoney.charge(player, KingdomsMoney.worth(PRICE_SILVER))) {
				return;
			}
		} else {
			ZFighterTraining.Data data = ZFighterTraining.of(player);
			if (data.tp() < PRICE_TP) {
				return;
			}
			player.setAttached(ZFighterTraining.DATA, data.withTp(data.tp() - PRICE_TP));
		}
		leave(player, teller, Component.translatable("message.jaymospowers.zfighter_afterlife_teller_paid", teller.getDisplayName())
			.withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	/**
	 * (0.19.33) Paid from her talk screen: with the choice there she asks it herself ({@link #leave}); without it, as before,
	 * what came of it is her reply.
	 */
	private static void paid(ServerPlayer player, LivingEntity teller, boolean emeralds, Runnable back) {
		if (mayBeReborn(player)) {
			pay(player, teller, emeralds);
		} else {
			ZFighterNpcs.reply(player, teller, () -> pay(player, teller, emeralds), back);
		}
	}

	// ---------------------------------------------------------------- the tournament of the dead

	private static BlockPos ringCentre(ServerLevel level) {
		return palace(level) ? new BlockPos(SITE_X + HALL_RING_X, FLOOR - 1, SITE_Z + HALL_RING_Z)
			: new BlockPos(SITE_X + RING_X, FLOOR - 1, SITE_Z + PAVILION_Z);
	}

	private static void ring(ServerPlayer player, BlockPos bell) {
		ServerLevel level = player.level();
		level.playSound(null, bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 0.8F);
		// (Andy: the just "will still have to fight in the tournament as a non z fighter")
		if (!Powers.has(player, ZFighterPower.INSTANCE) && !com.jaymospowers.core.wounds.Karma.just(player)) {
			return;
		}
		if (GAUNTLETS.containsKey(player.getUUID())) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_ring_busy").withStyle(ChatFormatting.AQUA));
			return;
		}
		if (Boolean.TRUE.equals(player.getAttached(CHAMPION))) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_ring_won").withStyle(ChatFormatting.AQUA));
			return;
		}
		Gauntlet gauntlet = new Gauntlet();
		GAUNTLETS.put(player.getUUID(), gauntlet);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_ring_start", ROUNDS).withStyle(ChatFormatting.AQUA));
		// (O4) the dead come to watch
		ZFighterOtherWorldBeats.ringStarts(player, ringCentre(level));
		spawnSpirit(level, player, gauntlet);
	}

	private static void spawnSpirit(ServerLevel level, ServerPlayer player, Gauntlet gauntlet) {
		Vindicator spirit = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.EVENT);
		if (spirit == null) {
			endGauntlet(player);
			return;
		}
		double angle = level.getRandom().nextDouble() * Mth.TWO_PI;
		BlockPos c = ringCentre(level);
		spirit.snapTo(c.getX() + 0.5 + Math.cos(angle) * 8.0, FLOOR, c.getZ() + 0.5 + Math.sin(angle) * 8.0, level.getRandom().nextFloat() * 360.0F, 0.0F);
		spirit.getAttribute(Attributes.MAX_HEALTH).setBaseValue((SPIRIT_HEALTH + SPIRIT_HEALTH_PER_ROUND * (gauntlet.round - 1))
			* (Powers.has(player, ZFighterPower.INSTANCE) ? 1.0 : UNTRAINED_SPIRIT));
		spirit.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(SPIRIT_DAMAGE + SPIRIT_DAMAGE_PER_ROUND * (gauntlet.round - 1));
		spirit.setHealth(spirit.getMaxHealth());
		spirit.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		spirit.setCustomName(Component.translatable("entity.jaymospowers.spirit_fighter", gauntlet.round));
		spirit.setCustomNameVisible(true);
		spirit.setGlowingTag(true);
		spirit.addTag(SPIRIT_TAG);
		spirit.setPersistenceRequired();
		spirit.setTarget(player);
		// (O4) an old fighter with a name and a style; the last, a master he knew, if one has died
		ZFighterOtherWorldBeats.spirit(player, spirit, gauntlet.round, gauntlet.round >= ROUNDS);
		gauntlet.master = spirit.entityTags().contains(ZFighterOtherWorldBeats.MASTER_SPIRIT_TAG);
		gauntlet.foe = spirit.getUUID();
		gauntlet.down = false;
		level.addFreshEntity(spirit);
		level.sendParticles(ParticleTypes.SOUL, spirit.getX(), spirit.getY() + 1.0, spirit.getZ(), 20, 0.3, 0.6, 0.3, 0.02);
	}

	/** Each second: a spirit fighter down brings the next, the last brings the title; a fighter who left or fell calls it off. */
	private static void gauntlets(MinecraftServer server, ServerLevel world) {
		for (Iterator<Map.Entry<UUID, Gauntlet>> it = GAUNTLETS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Gauntlet> entry = it.next();
			Gauntlet gauntlet = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || player.level() != world || !inOtherWorld(player)
				|| player.distanceToSqr(Vec3.atCenterOf(ringCentre(world))) > RING_LEASH * RING_LEASH) {
				discardFoe(world, gauntlet);
				it.remove();
				if (player != null) {
					player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_ring_off").withStyle(ChatFormatting.GRAY));
					ZFighterOtherWorldBeats.ringOff(player);
				}
				continue;
			}
			if (!gauntlet.down) {
				if (!(world.getEntity(gauntlet.foe) instanceof LivingEntity foe) || !foe.isAlive()) {
					// gone without falling (a reload): the bout starts over
					spawnSpirit(world, player, gauntlet);
				}
				continue;
			}
			if (Powers.has(player, ZFighterPower.INSTANCE)) {
				ZFighterTraining.grant(player, ROUND_TP * gauntlet.round);
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_ring_won_round", gauntlet.round, ROUND_TP * gauntlet.round)
					.withStyle(ChatFormatting.AQUA));
			} else {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.karma.ring_won_round", gauntlet.round).withStyle(ChatFormatting.AQUA));
			}
			// (O4) the crowd of halos cheers; a master met last says a word
			ZFighterOtherWorldBeats.roundWon(player, gauntlet.round, gauntlet.round >= ROUNDS, gauntlet.master, gauntlet.fell);
			if (gauntlet.round >= ROUNDS) {
				player.setAttached(CHAMPION, true);
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_ring_champion").withStyle(ChatFormatting.GOLD));
				heavenlyPiece(player);
				world.playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 1.0F);
				it.remove();
				continue;
			}
			gauntlet.round++;
			spawnSpirit(world, player, gauntlet);
		}
	}

	/**
	 * (0.17.169, with Jaymo's Kingdoms) A champion's prize: the next piece of the Heavenly Mantle he hasn't been given yet
	 * ({@link #HEAVENLY}, in that order, each marked on him by a tag), until he has all four.
	 */
	private static void heavenlyPiece(ServerPlayer player) {
		for (String piece : HEAVENLY) {
			String tag = "jaymospowers.heavenly." + piece;
			if (player.entityTags().contains(tag)) {
				continue;
			}
			Optional<Item> item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymoskingdoms", piece));
			if (item.isEmpty()) {
				return;
			}
			player.addTag(tag);
			ItemStack stack = new ItemStack(item.get());
			if (!player.getInventory().add(stack)) {
				player.spawnAtLocation(player.level(), stack);
			}
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_afterlife_heavenly", stack.getHoverName())
				.withStyle(ChatFormatting.GOLD));
			return;
		}
	}

	private static void discardFoe(ServerLevel world, Gauntlet gauntlet) {
		if (gauntlet.foe != null && world.getEntity(gauntlet.foe) instanceof Mob foe) {
			foe.discard();
		}
	}

	private static void endGauntlet(ServerPlayer player) {
		Gauntlet gauntlet = GAUNTLETS.remove(player.getUUID());
		if (gauntlet != null && player.level().getServer().getLevel(WindAether.AETHER) instanceof ServerLevel world) {
			discardFoe(world, gauntlet);
			ZFighterOtherWorldBeats.ringOff(player);
		}
	}

	// ---------------------------------------------------------------- the NPCs

	private record Npc(String tag, String name, Vec3 at) {
	}

	private static List<Npc> npcs(ServerLevel world) {
		if (palace(world)) {
			return List.of(
				new Npc(JUDGE_TAG, "entity.jaymospowers.afterlife_judge", new Vec3(SITE_X + 0.5, FLOOR, SITE_Z - 3.5)),
				new Npc(MASTER_TAG, "entity.jaymospowers.afterlife_master", new Vec3(SITE_X + HALL_MASTER_X, FLOOR, SITE_Z + HALL_MASTER_Z)),
				new Npc(TELLER_TAG, "entity.jaymospowers.fortune_teller", new Vec3(SITE_X + HALL_TELLER_X, FLOOR, SITE_Z + HALL_TELLER_Z)));
		}
		return List.of(
			new Npc(JUDGE_TAG, "entity.jaymospowers.afterlife_judge", new Vec3(SITE_X + 0.5, FLOOR, SITE_Z - 3.5)),
			new Npc(MASTER_TAG, "entity.jaymospowers.afterlife_master", new Vec3(SITE_X + 0.5, FLOOR, SITE_Z + PAVILION_Z - 3.5)),
			new Npc(TELLER_TAG, "entity.jaymospowers.fortune_teller", new Vec3(SITE_X + TENT_X + 0.5, FLOOR, SITE_Z + PAVILION_Z + 0.5)));
	}

	/** Puts back any NPC missing from where a player is near (they never leave and cannot be hurt, but a chunk can lose them). */
	private static void ensureNpcs(ServerLevel world) {
		for (Npc npc : npcs(world)) {
			BlockPos spot = BlockPos.containing(npc.at());
			// (0.20.94) Andy: "the judges keep multiplying": a chunk's blocks load before its creatures, so one looked for too
			// soon was never there and another was made each time someone arrived. Only once its creatures are in; and any
			// second one is sent away.
			if (!world.areEntitiesLoaded(ChunkPos.containing(spot).pack())) {
				continue;
			}
			boolean near = false;
			for (ServerPlayer player : world.players()) {
				if (player.distanceToSqr(npc.at()) <= NPC_NEAR * NPC_NEAR) {
					near = true;
					break;
				}
			}
			if (!near || !com.jaymospowers.core.Loaded.made(world, spot)) {
				continue;
			}
			AABB around = new AABB(spot).inflate(6.0, 4.0, 6.0);
			List<LivingEntity> there = world.getEntitiesOfClass(LivingEntity.class, around.inflate(10.0, 4.0, 10.0),
				e -> e.entityTags().contains(npc.tag()));
			if (there.isEmpty()) {
				ZFighterSites.spawnNpc(world, npc.at(), npc.tag(), npc.name(), new MerchantOffers());
			}
			for (int i = 1; i < there.size(); i++) {
				there.get(i).discard();
			}
		}
	}

	// ---------------------------------------------------------------- building

	/** Sets a block at (x, y, z) in site coordinates (x and z from the site's origin; y is the world's). */
	private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
		level.setBlock(new BlockPos(SITE_X + x, y, SITE_Z + z), state, Block.UPDATE_CLIENTS);
	}

	/**
	 * The platform in the sky: an ellipse of grass over dirt over holystone that hangs deeper at its middle (so it reads as a small
	 * island from below), with the air over it cleared of any islet that drifts there. Built before the rest, which overwrites its top.
	 */
	private static void platform(ServerLevel level) {
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockState grass = AetherBlocks.AETHER_GRASS_BLOCK.defaultBlockState();
		BlockState dirt = AetherBlocks.AETHER_DIRT.defaultBlockState();
		BlockState stone = AetherBlocks.HOLYSTONE.defaultBlockState();
		for (int x = PLATFORM_CX - PLATFORM_HX; x <= PLATFORM_CX + PLATFORM_HX; x++) {
			for (int z = PLATFORM_CZ - PLATFORM_HZ; z <= PLATFORM_CZ + PLATFORM_HZ; z++) {
				double u = Math.pow((x - PLATFORM_CX) / (double)PLATFORM_HX, 2.0) + Math.pow((z - PLATFORM_CZ) / (double)PLATFORM_HZ, 2.0);
				if (u > 1.0) {
					continue;
				}
				int depth = 1 + (int)Math.round((PLATFORM_DEPTH - 1) * (1.0 - Math.sqrt(u)));
				for (int up = 0; up < CLEAR_HEIGHT; up++) {
					BlockPos at = new BlockPos(SITE_X + x, FLOOR + up, SITE_Z + z);
					if (!level.getBlockState(at).isAir()) {
						level.setBlock(at, air, Block.UPDATE_CLIENTS);
					}
				}
				set(level, x, FLOOR - 1, z, grass);
				for (int down = 2; down <= depth + 1; down++) {
					set(level, x, FLOOR - down, z, down == 2 ? dirt : stone);
				}
			}
		}
	}

	/** The platform, the hall, the road, the pavilion, the ring and the tent: built once, the first time anyone wakes here. */
	private static void build(ServerLevel level) {
		BlockState quartz = Blocks.QUARTZ_BRICKS.defaultBlockState();
		BlockState smooth = Blocks.SMOOTH_QUARTZ.defaultBlockState();
		BlockState pillar = Blocks.QUARTZ_PILLAR.defaultBlockState();
		BlockState chiseled = Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState();
		if (palace(level)) {
			// the palace is built already: only the tournament's ring is marked out on its floor, with the bell on its plinth
			// and soul lanterns light the way down the hall
			tourneyRing(level, HALL_RING_X, HALL_RING_Z, smooth, chiseled);
			for (int z = HALL_CZ - HALL_HZ; z <= HALL_CZ + HALL_HZ + 14; z += HALL_LANTERNS) {
				for (int x : new int[] {HALL_CX - HALL_LANTERN_X, HALL_CX + HALL_LANTERN_X}) {
					set(level, x, FLOOR, z, chiseled);
					set(level, x, FLOOR + 1, z, Blocks.SOUL_LANTERN.defaultBlockState());
				}
			}
			return;
		}
		platform(level);
		BlockState slab = Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState();
		// the judge's hall: a smooth floor, a ring of pillars and a flat roof, open to the south
		for (int x = -7; x <= 7; x++) {
			for (int z = -7; z <= 7; z++) {
				set(level, x, FLOOR - 1, z, (x + z) % 2 == 0 ? smooth : quartz);
			}
		}
		for (int x = -6; x <= 6; x++) {
			for (int z = -6; z <= 6; z++) {
				boolean wall = z == -6 || Math.abs(x) == 6 && z < 5;
				boolean column = (Math.abs(x) == 6 || z == -6) && (x % 3 == 0 || z % 3 == 0);
				for (int up = 0; up < 5; up++) {
					set(level, x, FLOOR + up, z, wall && up < 4 && !column ? Blocks.GLASS.defaultBlockState()
						: column ? pillar : Blocks.AIR.defaultBlockState());
				}
				set(level, x, FLOOR + 5, z, slab);
			}
		}
		set(level, 0, FLOOR, -5, chiseled);
		set(level, 0, FLOOR + 1, -5, Blocks.SOUL_LANTERN.defaultBlockState());
		set(level, -2, FLOOR, -3, chiseled);
		set(level, 2, FLOOR, -3, chiseled);
		// the road
		for (int z = 8; z <= PAVILION_Z; z++) {
			for (int x = -ROAD_HALF_WIDTH; x <= ROAD_HALF_WIDTH; x++) {
				set(level, x, FLOOR - 1, z, z % 8 == 0 ? chiseled : quartz);
			}
			if (z % 10 == 0) {
				for (int side : new int[] {-ROAD_HALF_WIDTH - 1, ROAD_HALF_WIDTH + 1}) {
					set(level, side, FLOOR - 1, z, chiseled);
					set(level, side, FLOOR, z, pillar);
					set(level, side, FLOOR + 1, z, Blocks.SOUL_LANTERN.defaultBlockState());
				}
			}
		}
		// the pavilion: a round platform with four pillars and a roof
		disc(level, 0, PAVILION_Z, 9, smooth);
		for (int[] corner : new int[][] {{-6, -6}, {6, -6}, {-6, 6}, {6, 6}}) {
			for (int up = 0; up < 5; up++) {
				set(level, corner[0], FLOOR + up, PAVILION_Z + corner[1], pillar);
			}
			set(level, corner[0], FLOOR + 5, PAVILION_Z + corner[1], chiseled);
		}
		for (int x = -6; x <= 6; x++) {
			for (int z = -6; z <= 6; z++) {
				set(level, x, FLOOR + 5, PAVILION_Z + z, slab);
			}
		}
		set(level, 0, FLOOR + 4, PAVILION_Z, Blocks.SOUL_LANTERN.defaultBlockState());
		// the tournament ring: a wide floor with a raised rim and the bell on a plinth
		tourneyRing(level, RING_X, PAVILION_Z, smooth, chiseled);
		for (int x = 9; x <= RING_X - RING_RADIUS; x++) {
			for (int z = -1; z <= 1; z++) {
				set(level, x, FLOOR - 1, PAVILION_Z + z, quartz);
			}
		}
		// the fortune teller's tent: a purple floor, four posts, a purpur roof
		disc(level, TENT_X, PAVILION_Z, 5, Blocks.PURPUR_BLOCK.defaultBlockState());
		for (int[] corner : new int[][] {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) {
			for (int up = 0; up < 4; up++) {
				set(level, TENT_X + corner[0], FLOOR + up, PAVILION_Z + corner[1], Blocks.PURPUR_PILLAR.defaultBlockState());
			}
		}
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				set(level, TENT_X + x, FLOOR + 4, PAVILION_Z + z, Blocks.PURPUR_SLAB.defaultBlockState());
			}
		}
		set(level, TENT_X, FLOOR + 3, PAVILION_Z, Blocks.SOUL_LANTERN.defaultBlockState());
		set(level, TENT_X + 2, FLOOR, PAVILION_Z, Blocks.AMETHYST_CLUSTER.defaultBlockState());
		for (int x = TENT_X + 5; x <= -9; x++) {
			for (int z = -1; z <= 1; z++) {
				set(level, x, FLOOR - 1, PAVILION_Z + z, quartz);
			}
		}
	}

	private static void tourneyRing(ServerLevel level, int cx, int cz, BlockState smooth, BlockState chiseled) {
		disc(level, cx, cz, RING_RADIUS, smooth);
		for (int x = -RING_RADIUS; x <= RING_RADIUS; x++) {
			for (int z = -RING_RADIUS; z <= RING_RADIUS; z++) {
				double d = Math.sqrt(x * x + z * z);
				if (d > RING_RADIUS - 1.0 && d <= RING_RADIUS + 0.5) {
					set(level, cx + x, FLOOR - 1, cz + z, chiseled);
				}
			}
		}
		set(level, cx, FLOOR, cz, chiseled);
		set(level, cx, FLOOR + 1, cz, Blocks.BELL.defaultBlockState());
	}

	private static void disc(ServerLevel level, int cx, int cz, int radius, BlockState floor) {
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				if (x * x + z * z <= radius * radius + 1) {
					set(level, cx + x, FLOOR - 1, cz + z, floor);
				}
			}
		}
	}
}
