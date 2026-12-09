package com.jaymospowers.power.zfighter;

import com.jaymospowers.combat.Stagger;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Karma;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Patrol's warrants as cases (Z Fighter beat sheet GP3 and the GP4 twist; Andy's answers q15, q16 and q18). A licensed officer
 * landing on a far world is given a warrant ({@link ZFighterPatrol#arrived}), but the wanted man no longer stands glowing a short
 * walk away:
 * <ul>
 * <li><b>Where he was seen.</b> His camp is {@link #CAMP_MIN} to {@link #CAMP_MAX} blocks off. Anyone on that world you say a word
 * to on the hails wheel (a native of the world's camp, any villager) tells you the way he went and draws your eye that way. A world
 * with nobody to ask has his pod's crash scar instead, a burnt trench a short way off that points where he walked.</li>
 * <li><b>His tracks.</b> For the last {@link #TRACKS} blocks to his camp his footprints show near you. Once you have stood on them
 * he glows, as the old warrants did from the start.</li>
 * <li><b>The bust.</b> Walk in and he bolts out the back of his camp; if nobody is within {@link #ESCAPE} blocks of him while he
 * runs he is gone and the warrant with him, else he turns and fights after {@link #BOLT_TICKS}. With a partner you can play your
 * parts first (on the partner's word, "You talk, I watch the back" or the other way round): done right, the one watching the back
 * cuts him off, he doesn't run, and the first blow on him staggers him. Brought down (or downed) he is arrested: the bounty, the
 * arrest counted, and a Patrol pod comes down to take him away.</li>
 * <li><b>Framed.</b> One warrant in {@link #FRAMED_ONE_IN} is wrong. He doesn't fight; he pleads on the hails bubble and hands you the
 * occupier's seal on the charges. Let him go and there's no bounty, and the next patrolman to come by asks what happened
 * ({@link ZFighterPatrolBeats}): the truth costs nothing, a lie is a lie. Bring him in anyway and you're paid, and it counts as
 * hurting someone.</li>
 * </ul>
 */
public final class PatrolCases {
	// ---- tuning ----
	/** How far off his camp is, and how far out from it his footprints run (blocks). */
	static final int CAMP_MIN = 150, CAMP_MAX = 230, TRACKS = 100;
	/** The crash scar: how far toward his camp from where you landed, and how long its trench is. */
	static final int SCAR_AT = 26, SCAR_LENGTH = 8;
	/** How near the scar you must come to read it; how near the trail is near enough to have found it (blocks). */
	static final double SCAR_READ = 5.0, ON_TRAIL = 3.0;
	/** Footprints shown within this of you (blocks), every this many ticks, a print every this many blocks. */
	static final double PRINTS_SEEN = 26.0, PRINT_STEP = 2.5;
	static final int PRINTS_EVERY = 40;
	/** He is put at his camp once his officer is this near it (blocks). */
	static final double SPAWN_NEAR = 112.0;
	/** Walking in on him this near starts the bust (blocks); the back and front spots this far out from his fire. */
	static final double CONFRONT = 9.0, BACK = 6.0, FRONT = 5.0, IN_PLACE = 3.5, WATCHER_IN_PLACE = 5.0;
	/** A partner who has walked in waits this long (ticks) for the officer to be at the back before he speaks anyway. */
	static final int WAIT_FOR_WATCHER = 600;
	/** He runs this far out the back, for at most this long, and is gone if no one is within {@link #ESCAPE} of him while he does. */
	static final double BOLT_FAR = 60.0, ESCAPE = 56.0;
	static final int BOLT_TICKS = 240;
	static final float BOLT_SPEED = 1.35F;
	/** One warrant in this many is a framed man. */
	static final int FRAMED_ONE_IN = 5;
	/** The weight of bringing a framed man in anyway: a hurt, as the Keeper counts them. */
	static final float FRAMED_KARMA = -2.0F;
	/** How long after an arrest the Patrol's pod that takes him away is waited for before he is simply gone (ticks). */
	static final int COLLECT_LIMIT = 400;
	/** Lines: his words on the bust, the plea, what the asked say. */
	static final int BUST_LINES = 3, PLEA_LINES = 3, SEEN_LINES = 3;

	static final String FRAMED_TAG = "jaymospowers.patrol_framed";

	/** Roles for a bust: none, you talk while your partner watches the back, your partner talks while you watch it. */
	static final int ROLES_NONE = 0, YOU_TALK = 1, PARTNER_TALKS = 2;

	/** One warrant: whose, the wanted man, his world, his camp and what has come of it. */
	static final class Case {
		final UUID owner;
		final ResourceKey<Level> level;
		final int dest, rank, name;
		final BlockPos camp;
		/** Out from the camp toward where he came from: his trail runs in along this. */
		final Vec3 out;
		final boolean framed;
		@Nullable UUID criminal;
		@Nullable BlockPos scar;
		boolean built, lead, tracked, confronted, bolting, pleaded, surprise, done;
		int roles;
		long boltUntil, partnerAt;

		Case(UUID owner, ResourceKey<Level> level, int dest, int rank, int name, BlockPos camp, Vec3 out, boolean framed) {
			this.owner = owner;
			this.level = level;
			this.dest = dest;
			this.rank = rank;
			this.name = name;
			this.camp = camp;
			this.out = out;
			this.framed = framed;
		}

		Component wanted() {
			return Component.translatable("entity.jaymospowers.wanted." + name);
		}

		Vec3 fire() {
			return Vec3.atBottomCenterOf(camp);
		}

		Vec3 back() {
			return fire().subtract(out.scale(BACK));
		}

		Vec3 front() {
			return fire().add(out.scale(FRONT));
		}

		Vec3 trailStart() {
			return fire().add(out.scale(TRACKS));
		}
	}

	private static final List<Case> CASES = new ArrayList<>();

	private PatrolCases() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(PatrolCases::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CASES.clear());
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> hurt(entity, source, damageTaken));
	}

	// ---------------------------------------------------------------- asked by ZFighterPatrol

	/** Whether {@code player} holds an open warrant. */
	static boolean holding(ServerPlayer player) {
		return of(player) != null;
	}

	static @Nullable Case of(ServerPlayer player) {
		for (Case c : CASES) {
			if (c.owner.equals(player.getUUID()) && !c.done) {
				return c;
			}
		}
		return null;
	}

	/** Whether {@code e} is the wanted man of an open warrant (else, loaded after a restart, he goes). */
	static boolean tracked(Entity e) {
		for (Case c : CASES) {
			if (e.getUUID().equals(c.criminal)) {
				return true;
			}
		}
		return false;
	}

	/** What the license says of the warrant {@code player} holds, or null if none. */
	static @Nullable Component held(ServerPlayer player) {
		Case c = of(player);
		if (c == null || player.level().dimension() != c.level) {
			return null;
		}
		Entity criminal = c.criminal == null ? null : player.level().getEntity(c.criminal);
		if (criminal != null && c.tracked) {
			return Component.translatable("message.jaymospowers.patrol.holding", criminal.getDisplayName(), (int)Math.round(player.distanceTo(criminal)));
		}
		return Component.translatable("message.jaymospowers.patrol.holding_case", c.wanted());
	}

	/**
	 * A case is opened for {@code player} on far world {@code dest}: his camp is set down far off, and on a world with nobody to ask,
	 * his pod's crash scar. False if no ground for a camp was found.
	 */
	static boolean open(ServerPlayer player, ZFighterSpace.Dest dest, int destIndex, int rank) {
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		BlockPos camp = null;
		if (dest.kind() == ZFighterSpace.Kind.WRECKS) {
			BlockPos best = null;
			for (BlockPos deck : MawWorld.decks()) {
				double d = Math.sqrt(deck.distSqr(player.blockPosition()));
				if (d >= CAMP_MIN * 0.6 && (best == null || random.nextInt(3) == 0)) {
					best = deck;
				}
			}
			camp = best;
		}
		for (int tries = 0; tries < 12 && camp == null; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = CAMP_MIN + random.nextDouble() * (CAMP_MAX - CAMP_MIN);
			int x = Mth.floor(player.getX() + Math.cos(angle) * distance), z = Mth.floor(player.getZ() + Math.sin(angle) * distance);
			level.getChunk(x >> 4, z >> 4);
			camp = ground(level, dest, x, z);
		}
		if (camp == null) {
			return false;
		}
		Vec3 out = new Vec3(player.getX() - camp.getX(), 0.0, player.getZ() - camp.getZ());
		out = out.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
		boolean framed = random.nextInt(FRAMED_ONE_IN) == 0;
		Case c = new Case(player.getUUID(), level.dimension(), destIndex, rank, random.nextInt(ZFighterPatrol.NAMES), camp, out, framed);
		int planet = ZFighterSpaceMissions.planetAt(destIndex);
		if (planet < 0 || !ZFighterPlanetBeats.hasCamp(level.getServer(), planet)) {
			// nobody on this world to ask: his pod came down hard on the way, and the scar points where he went
			c.scar = scar(level, dest, player, camp);
		}
		CASES.add(c);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.patrol.warrant", c.wanted(),
			Component.translatable("space.jaymospowers.dest." + dest.key()), KingdomsMoney.text(player, KingdomsMoney.worth(ZFighterPatrol.bounty(rank))))
			.withStyle(ChatFormatting.GOLD));
		player.sendOverlayMessage(Component.translatable(c.scar != null ? "message.jaymospowers.patrol.case_scar" : "message.jaymospowers.patrol.case_ask")
			.withStyle(ChatFormatting.GRAY));
		return true;
	}

	private static @Nullable BlockPos ground(ServerLevel level, ZFighterSpace.Dest dest, int x, int z) {
		return dest.kind() == ZFighterSpace.Kind.FORGE ? ZFighterSpace.forgeFloor(level, x, z) : ZFighterSpace.surface(level, x, z);
	}

	/** His pod's crash scar: a burnt trench from where it hit, pointing to his camp. Null if there was no ground for it. */
	private static @Nullable BlockPos scar(ServerLevel level, ZFighterSpace.Dest dest, ServerPlayer player, BlockPos camp) {
		Vec3 toward = new Vec3(camp.getX() - player.getX(), 0.0, camp.getZ() - player.getZ()).normalize();
		Vec3 start = player.position().add(toward.scale(SCAR_AT));
		BlockPos first = null;
		for (int i = 0; i < SCAR_LENGTH; i++) {
			Vec3 at = start.add(toward.scale(i));
			BlockPos feet = ground(level, dest, Mth.floor(at.x), Mth.floor(at.z));
			if (feet == null) {
				continue;
			}
			if (first == null) {
				first = feet;
			}
			// wider where it struck, narrowing to the end of the slide
			int half = i < 3 ? 1 : 0;
			Vec3 side = new Vec3(-toward.z, 0.0, toward.x);
			for (int s = -half; s <= half; s++) {
				BlockPos floor = BlockPos.containing(at.x + side.x * s, feet.getY() - 1, at.z + side.z * s);
				BlockState was = level.getBlockState(floor);
				if (was.isAir() || !was.getFluidState().isEmpty() || level.getBlockEntity(floor) != null) {
					continue;
				}
				level.setBlock(floor, (i + s) % 3 == 0 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState(), 3);
			}
		}
		return first;
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		if (CASES.isEmpty()) {
			return;
		}
		long now = server.overworld().getGameTime();
		for (Iterator<Case> it = CASES.iterator(); it.hasNext();) {
			Case c = it.next();
			if (c.done) {
				it.remove();
				continue;
			}
			ServerLevel level = server.getLevel(c.level);
			ServerPlayer owner = server.getPlayerList().getPlayer(c.owner);
			if (level == null || owner == null || owner.level() != level) {
				// his officer has left his world (or the game): he gets away
				Entity criminal = level == null || c.criminal == null ? null : level.getEntity(c.criminal);
				if (criminal != null) {
					criminal.discard();
				}
				it.remove();
				if (owner != null) {
					owner.sendSystemMessage(Component.translatable("message.jaymospowers.patrol.escaped", c.wanted()).withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			if (now % 10 == 0) {
				step(level, owner, c, now);
			}
			if (now % PRINTS_EVERY == 0) {
				prints(level, owner, c);
			}
		}
	}

	private static void step(ServerLevel level, ServerPlayer owner, Case c, long now) {
		// the scar, read
		if (!c.lead && c.scar != null && owner.position().distanceToSqr(Vec3.atBottomCenterOf(c.scar)) <= SCAR_READ * SCAR_READ) {
			c.lead = true;
			level.playSound(null, c.scar, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8F, 0.7F);
			level.sendParticles(owner, ParticleTypes.SMOKE, false, false, c.scar.getX() + 0.5, c.scar.getY() + 0.2, c.scar.getZ() + 0.5, 20, 1.0, 0.2, 1.0, 0.01);
			lookToward(owner, c);
		}
		double toCamp = horizontal(owner.position(), c.fire());
		// on his tracks: he glows from here on
		if (!c.tracked && toCamp <= TRACKS + ON_TRAIL && toSegment(owner.position(), c.trailStart(), c.fire()) <= ON_TRAIL) {
			c.tracked = true;
			level.playSound(null, owner.blockPosition(), SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 0.6F, 0.8F);
		}
		ZFighterRogue criminal = c.criminal == null ? null : level.getEntity(c.criminal) instanceof ZFighterRogue r ? r : null;
		if (c.criminal == null && toCamp <= SPAWN_NEAR) {
			criminal = put(level, owner, c);
		}
		if (criminal == null) {
			return;
		}
		if (!criminal.isAlive() || Downed.isDowned(criminal)) {
			arrested(level, owner, c, criminal, false);
			return;
		}
		if (c.tracked && !criminal.hasEffect(MobEffects.GLOWING)) {
			criminal.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20 * 60 * 60, 0, false, false));
		}
		if (c.framed) {
			if (!c.pleaded && owner.distanceTo(criminal) <= CONFRONT) {
				c.pleaded = true;
				plead(level, owner, c, criminal);
			}
			return;
		}
		if (c.bolting) {
			bolt(level, owner, c, criminal, now);
			return;
		}
		if (c.confronted) {
			return;
		}
		LivingEntity partner = ZFighterPatrolBeats.partnerOf(owner);
		if (partner != null && partner.distanceTo(criminal) > 48.0) {
			partner = null;
		}
		if (partner != null && c.roles == YOU_TALK && owner.distanceTo(criminal) <= CONFRONT) {
			// you walked in; he turns for the back, and your partner is there or isn't
			confront(level, owner, c, criminal, partner, partner.position().distanceTo(c.back()) <= IN_PLACE ? partner : null, now);
		} else if (partner != null && c.roles == PARTNER_TALKS) {
			if (partner.position().distanceTo(c.front()) <= IN_PLACE) {
				if (c.partnerAt == 0L) {
					c.partnerAt = now;
				}
				boolean ready = owner.position().distanceTo(c.back()) <= WATCHER_IN_PLACE;
				if (ready || now - c.partnerAt >= WAIT_FOR_WATCHER || owner.distanceTo(criminal) <= CONFRONT) {
					confront(level, owner, c, criminal, partner, ready ? owner : null, now);
				}
			} else if (owner.distanceTo(criminal) <= CONFRONT * 0.6) {
				// you walked straight in before your partner was at the front
				confront(level, owner, c, criminal, partner, null, now);
			}
		} else if (owner.distanceTo(criminal) <= CONFRONT || partner != null && partner.distanceTo(criminal) <= CONFRONT) {
			confront(level, owner, c, criminal, partner, null, now);
		}
	}

	/** He is put down at his camp, the camp made around him. */
	private static @Nullable ZFighterRogue put(ServerLevel level, ServerPlayer owner, Case c) {
		level.getChunk(c.camp.getX() >> 4, c.camp.getZ() >> 4);
		if (!c.built) {
			c.built = true;
			camp(level, c);
		}
		ZFighterRogue fighter = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (fighter == null) {
			return null;
		}
		double tougher = 1.0 + ZFighterPatrol.RANK_TOUGHER * c.rank;
		Vec3 seat = c.fire().add(new Vec3(-c.out.z, 0.0, c.out.x).scale(1.6));
		fighter.snapTo(seat.x, c.camp.getY(), seat.z, (float)(Mth.atan2(c.out.z, c.out.x) * Mth.RAD_TO_DEG) - 90.0F, 0.0F);
		fighter.become(ZFighterRogue.TYRANT, c.wanted());
		double health = ZFighterRogue.TYRANT_HEALTH * ZFighterPatrol.WARRANT_HEALTH * tougher;
		fighter.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		fighter.setHealth((float)health);
		fighter.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ZFighterRogue.TYRANT_DAMAGE * ZFighterPatrol.WARRANT_DAMAGE * tougher);
		fighter.addTag(ZFighterPatrol.WANTED_TAG);
		if (c.framed) {
			fighter.addTag(FRAMED_TAG);
		}
		fighter.setPersistenceRequired();
		c.criminal = fighter.getUUID();
		level.addFreshEntity(fighter);
		return fighter;
	}

	/** His camp: a lit fire, a log to sit on, a bedroll, set only where there's room. */
	private static void camp(ServerLevel level, Case c) {
		BlockPos fire = c.camp;
		place(level, fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
		Vec3 side = new Vec3(-c.out.z, 0.0, c.out.x);
		Direction.Axis along = Math.abs(c.out.x) > Math.abs(c.out.z) ? Direction.Axis.Z : Direction.Axis.X;
		BlockPos log = BlockPos.containing(c.fire().add(side.scale(-2.0)));
		place(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, log), Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, along));
		BlockPos roll = BlockPos.containing(c.fire().subtract(c.out.scale(2.5)));
		place(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, roll), Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.BROWN).defaultBlockState());
	}

	private static void place(ServerLevel level, BlockPos at, BlockState state) {
		BlockState under = level.getBlockState(at.below());
		if (level.getBlockState(at).isAir() && under.isSolidRender() && under.getFluidState().isEmpty()) {
			level.setBlock(at, state, 3);
		}
	}

	/** His footprints near {@code owner}: from where his trail starts in to his fire. */
	private static void prints(ServerLevel level, ServerPlayer owner, Case c) {
		if (horizontal(owner.position(), c.fire()) > TRACKS + PRINTS_SEEN) {
			return;
		}
		Vec3 in = c.out.scale(-1.0);
		Vec3 start = c.trailStart();
		for (double d = 0.0; d <= TRACKS - 2.0; d += PRINT_STEP) {
			Vec3 at = start.add(in.scale(d));
			if (horizontal(at, owner.position()) > PRINTS_SEEN) {
				continue;
			}
			// left, right: a man walking in
			Vec3 side = new Vec3(-in.z, 0.0, in.x).scale((int)(d / PRINT_STEP) % 2 == 0 ? 0.3 : -0.3);
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at.add(side)));
			BlockState under = level.getBlockState(ground.below());
			if (!under.isAir()) {
				level.sendParticles(owner, new BlockParticleOption(ParticleTypes.BLOCK, under), false, false,
					at.x + side.x, ground.getY() + 0.05, at.z + side.z, 3, 0.08, 0.0, 0.08, 0.0);
			}
		}
	}

	// ---------------------------------------------------------------- the bust

	/**
	 * The bust starts: he says a word and turns for the back of his camp. {@code watcher}, the one at the back (null if nobody is
	 * where they should be), cuts him off: no run, and the first blow on him staggers him. Else he bolts.
	 */
	private static void confront(ServerLevel level, ServerPlayer owner, Case c, ZFighterRogue criminal, @Nullable LivingEntity partner,
		@Nullable LivingEntity watcher, long now) {
		c.confronted = true;
		ZFighterTales.tell(owner, criminal, Component.translatable("patrol.jaymospowers.case.bust." + level.getRandom().nextInt(BUST_LINES)));
		if (watcher != null) {
			c.surprise = true;
			criminal.getLookControl().setLookAt(watcher, 30.0F, 30.0F);
			level.playSound(null, criminal.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.8F, 0.8F);
			if (partner != null) {
				ZFighterTales.tell(owner, partner, Component.translatable(watcher == partner ? "patrol.jaymospowers.case.cut_off" : "patrol.jaymospowers.case.cut_off.you"));
			}
			criminal.setTarget(watcher);
			return;
		}
		if (partner != null && c.roles != ROLES_NONE) {
			ZFighterTales.tell(owner, partner, Component.translatable("patrol.jaymospowers.case.missed"));
		}
		c.bolting = true;
		c.boltUntil = now + BOLT_TICKS;
		criminal.setTarget(null);
	}

	/** He runs out the back; gone if nobody keeps near him, else he turns and fights when his run is done. */
	private static void bolt(ServerLevel level, ServerPlayer owner, Case c, ZFighterRogue criminal, long now) {
		Vec3 away = c.fire().subtract(c.out.scale(BOLT_FAR));
		LivingEntity partner = ZFighterPatrolBeats.partnerOf(owner);
		boolean kept = owner.distanceTo(criminal) <= ESCAPE || partner != null && partner.distanceTo(criminal) <= ESCAPE;
		if (!kept) {
			level.sendParticles(ParticleTypes.CLOUD, criminal.getX(), criminal.getY() + 1.0, criminal.getZ(), 16, 0.4, 0.6, 0.4, 0.05);
			criminal.discard();
			c.done = true;
			owner.sendSystemMessage(Component.translatable("message.jaymospowers.patrol.got_away", c.wanted()).withStyle(ChatFormatting.GRAY));
			return;
		}
		if (now >= c.boltUntil || criminal.position().distanceTo(away) < 4.0) {
			c.bolting = false;
			criminal.setTarget(owner);
			return;
		}
		criminal.getNavigation().moveTo(away.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(away.x), Mth.floor(away.z)), away.z, BOLT_SPEED);
	}

	/** The framed man's plea: he hands over the occupier's seal on the charges and asks to go. */
	private static void plead(ServerLevel level, ServerPlayer owner, Case c, ZFighterRogue criminal) {
		criminal.getNavigation().stop();
		criminal.getLookControl().setLookAt(owner, 30.0F, 30.0F);
		ItemStack seal = new ItemStack(Items.PAPER);
		seal.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.occupier_seal"));
		seal.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.occupier_seal.lore", c.wanted()))));
		ZFighterSagas.give(owner, seal);
		ZFighterNpcs.ask(owner, criminal, Component.translatable("patrol.jaymospowers.case.plea." + level.getRandom().nextInt(PLEA_LINES)), List.of(
			ZFighterNpcs.Option.of("patrol.jaymospowers.case.opt.let_go", true, () -> {
				if (c.done || !criminal.isAlive()) {
					return;
				}
				c.done = true;
				ZFighterTales.tell(owner, criminal, Component.translatable("patrol.jaymospowers.case.freed"));
				ZFighterPatrolBeats.letGo(owner, c.dest);
				ZFighterSagaBeats.later(60, () -> {
					if (criminal.isAlive()) {
						level.sendParticles(ParticleTypes.CLOUD, criminal.getX(), criminal.getY() + 1.0, criminal.getZ(), 16, 0.4, 0.6, 0.4, 0.05);
						criminal.discard();
					}
				});
			}),
			ZFighterNpcs.Option.of("patrol.jaymospowers.case.opt.bring_in", true, () -> {
				if (c.done || !criminal.isAlive()) {
					return;
				}
				ZFighterTales.tell(owner, criminal, Component.translatable("patrol.jaymospowers.case.taken"));
				Karma.add(owner, FRAMED_KARMA);
				arrested(level, owner, c, criminal, true);
			})));
	}

	/** He is brought in: the bounty, the arrest counted, and a Patrol pod comes down to take him away. */
	private static void arrested(ServerLevel level, ServerPlayer owner, Case c, ZFighterRogue criminal, boolean quietly) {
		if (c.done) {
			return;
		}
		c.done = true;
		ZFighterPatrol.countArrest(owner, c.wanted(), true);
		criminal.removeEffect(MobEffects.GLOWING);
		if (!criminal.isAlive()) {
			return;
		}
		if (quietly) {
			criminal.setNoAi(true);
		}
		ZFighterSpace.Dest dest = ZFighterSpace.DESTS[c.dest];
		BlockPos ground = null;
		for (int tries = 0; tries < 8 && ground == null; tries++) {
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			ground = ground(level, dest, Mth.floor(criminal.getX() + Math.cos(angle) * 6.0), Mth.floor(criminal.getZ() + Math.sin(angle) * 6.0));
		}
		if (ground == null) {
			ZFighterSagaBeats.later(COLLECT_LIMIT / 4, () -> gone(level, criminal));
			return;
		}
		ZFighterPatrol.writLand(level, ground, pod -> {
			gone(level, criminal);
			ZFighterPatrol.writLeave(level, pod);
		});
	}

	private static void gone(ServerLevel level, LivingEntity criminal) {
		if (!criminal.isRemoved()) {
			level.sendParticles(ParticleTypes.CLOUD, criminal.getX(), criminal.getY() + 0.5, criminal.getZ(), 16, 0.4, 0.4, 0.4, 0.05);
			criminal.discard();
		}
	}

	/** A wanted man dead outright (not downed first): brought in all the same. */
	static void died(LivingEntity dead) {
		if (!(dead.level() instanceof ServerLevel level) || !(dead instanceof ZFighterRogue rogue)) {
			return;
		}
		for (Case c : CASES) {
			if (dead.getUUID().equals(c.criminal) && !c.done) {
				ServerPlayer owner = level.getServer().getPlayerList().getPlayer(c.owner);
				if (owner != null && owner.level() == level) {
					arrested(level, owner, c, rogue, false);
				}
				c.done = true;
			}
		}
	}

	/** The first blow on a wanted man who was cut off out the back staggers him; one struck before the bust fights back. */
	private static void hurt(LivingEntity entity, DamageSource source, float taken) {
		if (taken <= 0.0F || !(entity.level() instanceof ServerLevel level) || !entity.entityTags().contains(ZFighterPatrol.WANTED_TAG)) {
			return;
		}
		for (Case c : CASES) {
			if (!entity.getUUID().equals(c.criminal)) {
				continue;
			}
			if (c.surprise) {
				c.surprise = false;
				Stagger.stagger(level, entity, source.getEntity() instanceof LivingEntity by ? by : null, source.getSourcePosition(), 1.0F, 0);
			} else if (!c.confronted && !c.framed && source.getEntity() instanceof LivingEntity by) {
				// struck before anyone walked in: no running now, he fights back
				c.confronted = true;
				c.bolting = false;
				if (entity instanceof ZFighterRogue rogue) {
					rogue.setTarget(by);
				}
			}
		}
	}

	// ---------------------------------------------------------------- holding off, asking, playing parts

	/** A framed man never fights; a wanted man fights no one before the bust, nor while he runs. */
	static boolean holds(ZFighterRogue rogue, @Nullable LivingEntity target) {
		if (!rogue.entityTags().contains(ZFighterPatrol.WANTED_TAG)) {
			return false;
		}
		if (rogue.entityTags().contains(FRAMED_TAG)) {
			return true;
		}
		for (Case c : CASES) {
			if (rogue.getUUID().equals(c.criminal)) {
				return !c.confronted || c.bolting;
			}
		}
		return false;
	}

	/**
	 * (From {@link ZFighterPatrolBeats#hailed}) A word on the hails wheel to someone on the world of {@code player}'s warrant (a
	 * native, a villager): where he was seen, and the view drawn that way. True if it was answered.
	 */
	static boolean asked(ServerPlayer player, LivingEntity who) {
		Case c = of(player);
		if (c == null || c.tracked || player.level().dimension() != c.level || !(who instanceof AbstractVillager || who.entityTags().contains(ZFighterPlanetBeats.NATIVE_TAG))
			|| who.entityTags().contains(ZFighterPatrol.TAG)) {
			return false;
		}
		Vec3 to = c.fire().subtract(who.position());
		int hundreds = Math.max(1, (int)Math.round(Math.sqrt(to.x * to.x + to.z * to.z) / 100.0));
		ZFighterTales.tell(player, who, Component.translatable("patrol.jaymospowers.case.seen." + player.getRandom().nextInt(SEEN_LINES), c.wanted(),
			Component.translatable("patrol.jaymospowers.case.dir." + compass(to)), hundreds));
		c.lead = true;
		lookToward(player, c);
		return true;
	}

	/** Whether {@code player} has a case on this world that hasn't come to the bust yet (parts can be played). */
	static boolean bustAhead(ServerPlayer player) {
		Case c = of(player);
		return c != null && !c.framed && !c.confronted && player.level().dimension() == c.level;
	}

	/** Parts are picked for the bust ({@link #YOU_TALK} or {@link #PARTNER_TALKS}). */
	static void roles(ServerPlayer player, int roles) {
		Case c = of(player);
		if (c != null && !c.confronted) {
			c.roles = roles;
			c.partnerAt = 0L;
		}
	}

	/** Where {@code officer}'s partner should be walking for the bust (the back, or the front), or null: he does as he likes. */
	static @Nullable Vec3 partnerJob(ServerPlayer officer) {
		Case c = of(officer);
		if (c == null || c.confronted || c.roles == ROLES_NONE || c.criminal == null || officer.level().dimension() != c.level
			|| horizontal(officer.position(), c.fire()) > TRACKS) {
			return null;
		}
		return c.roles == YOU_TALK ? c.back() : c.front();
	}

	// ---------------------------------------------------------------- helpers

	private static void lookToward(ServerPlayer player, Case c) {
		Vec3 to = c.fire().subtract(player.position());
		Vec3 flat = new Vec3(to.x, 0.0, to.z).normalize();
		ZFighterScenes.look(player, player.getEyePosition().add(flat.scale(30.0)), 50);
	}

	/** 0 north, 1 north-east ... 7 north-west, for a way {@code to}. */
	private static int compass(Vec3 to) {
		double angle = Math.toDegrees(Math.atan2(to.x, -to.z));
		return Math.floorMod((int)Math.round(angle / 45.0), 8);
	}

	private static double horizontal(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** How far {@code p} is from the segment {@code a}-{@code b}, flat. */
	private static double toSegment(Vec3 p, Vec3 a, Vec3 b) {
		double abx = b.x - a.x, abz = b.z - a.z;
		double len = abx * abx + abz * abz;
		double t = len <= 0.0 ? 0.0 : Mth.clamp(((p.x - a.x) * abx + (p.z - a.z) * abz) / len, 0.0, 1.0);
		double x = a.x + abx * t - p.x, z = a.z + abz * t - p.z;
		return Math.sqrt(x * x + z * z);
	}
}
