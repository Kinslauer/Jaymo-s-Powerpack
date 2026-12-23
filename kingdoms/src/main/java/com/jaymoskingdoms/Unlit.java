package com.jaymoskingdoms;

import com.jaymoskingdoms.graveyard.entities.CorruptedIllager;
import com.jaymoskingdoms.graveyard.init.TGItems;
import com.jaymoskingdoms.graveyard.item.DiaryPageItem;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Unlit (Andy's picks w1-w3, r1-r4, d1, d3, h3, 2026-12-18; lore "The Unlit"). Lantern Warden keepers who put their
 * own lanterns out: they are why The Graveyard's graves went untended. They serve The Graveyard's lich (the Corrupted
 * Champion), gathering staff fragments, bodies and anything written to raise him at the altar.
 * <ul>
 * <li><b>Who they are</b> (r1): MCA people of no realm in the sect's robes and bone masks ({@link Uniforms#unlit}); The
 * Graveyard's corrupted illagers ({@link CorruptedIllager}: acolyte, vindicator, pillager, evoker) are the thralls they
 * made of taken villagers, and fight on their side ({@link #SIDE}).</li>
 * <li><b>Ranks</b> (r2, r3): {@link Rank}. Acolytes from the start, Bonereaders from the Borderlands, Gravewrights from the
 * Wildlands, Deacons and the Hierophant from the Dread (as the Cordon's ranks come by world tier).</li>
 * <li><b>Their tongue</b> (r4): the land they were born in ({@link Speech#say} goes through {@link Languages}); their rites
 * in the Illager tongue ({@link #rite}, read word by word as {@link IllagerTongue} is learnt).</li>
 * <li><b>How they treat you</b> (d3): they fight anyone in their way (players, villagers, the Cordon, their rivals, w3)
 * but never the downed: the lone downed are carried to their cells instead ({@link UnlitCrypts#take}). A player with
 * malice past {@link Karma#GRUE_AT}, a corrupted power or the Ash Whisperer's oath passes them, till they strike one
 * ({@link #passes}, {@link #PROVOKED_TICKS}).</li>
 * <li><b>What they carry</b> (h3): an Acolyte a bone dagger and now and then a Chronicle page; a Bonereader stolen notes;
 * whoever holds a crypt's cells (a Deacon first) its cell key, dropped when they fall.</li>
 * </ul>
 * Where they are is {@link UnlitCrypts}: each crypt and altar held by a garrison.
 */
public final class Unlit {
	/** The sect's colour (soot and grave-light), for their words and casting. */
	public static final int COLOR = 0x8A7FA8;
	/** How far off they see someone to go after (blocks; underground, so near), and how often each looks (ticks). */
	static final double HUNT_RANGE = 24.0;
	static final int LOOK_EVERY = 10;
	/** How far from their post they keep when not fighting (blocks). */
	static final double POST_KEEP = 8.0;
	/** How near a downed one is looked for to carry off, how near they must stand to lift them, and how far "alone" reaches. */
	static final double TAKE_SEEK = 12.0, TAKE_REACH = 2.6, LONE_RANGE = 16.0;
	/** A passing player who strikes one of them is fair game to all of them this long (ticks). */
	static final long PROVOKED_TICKS = 20L * 45;
	/** A Bonereader's reading: how often (ticks), how far (blocks), its harm, and how long its slowness, weakness and mark last. */
	static final int READ_EVERY = 100, READ_SLOW = 60, READ_WEAK = 100, READ_MARK = 120;
	static final double READ_RANGE = 16.0;
	static final float READ_HARM = 3.0F;
	/** A Gravewright's (and the Hierophant's) raising: how often (ticks), how near the foe (blocks), how many at once, how long a raised one lasts. */
	static final int RAISE_EVERY = 240, RAISE_MOST = 3, HIEROPHANT_RAISE_MOST = 2;
	static final double RAISE_RANGE = 20.0;
	static final long RAISED_TICKS = 20L * 120;
	/** A Deacon's (and the Hierophant's) rally when first hurt to this share of its health: strength to the sect this near this long. */
	static final float RALLY_AT = 0.5F;
	static final double RALLY_RANGE = 14.0;
	static final int RALLY_TICKS = 400;
	/** The Hierophant a head taller. */
	static final double HIEROPHANT_SCALE = 1.2;
	/** Now and then each says something of the sect in its own tongue (one in this many looks), and how far it carries. */
	static final int IDLE_ONE_IN = 240;
	static final double SAY_RANGE = 16.0;
	/** A Chronicle page an Acolyte carries now and then (the page The Graveyard's acolytes carry). */
	static final float PAGE_CHANCE = 0.2F;
	static final String PAGE = "notes_64";
	/** Lines of each kind in the lang (speech.jaymoskingdoms.unlit.*). */
	static final int IDLE_LINES = 6, RITE_LINES = 5, SPOT_LINES = 4, TAKE_LINES = 3, PASS_LINES = 3, NOTES = 3;

	static final String SIDE = "unlit";

	/** The ranks (r2): health, blow, armour, pace and the world tier (ordinal) from which they're met. */
	public enum Rank {
		/** Takes the living: a bone dagger. */
		ACOLYTE("acolyte", 24, 4, 2, 0.36, 0),
		/** Reads the dead: a caster that slows, weakens and marks. */
		BONEREADER("bonereader", 22, 3, 1, 0.34, 1),
		/** Raises and binds thralls from the dead. */
		GRAVEWRIGHT("gravewright", 30, 5, 4, 0.32, 2),
		/** Leads (a procession, a crypt), rallies the rest, carries the cell keys. */
		DEACON("deacon", 44, 6, 6, 0.34, 3),
		/** At the altar: a boss who learns the harm it takes, as the Cordon's Arbiter does. */
		HIEROPHANT("hierophant", 280, 10, 10, 0.34, 3);

		private final String key;
		final double health, damage, armour, speed;
		final int tier;

		Rank(String key, double health, double damage, double armour, double speed, int tier) {
			this.key = key;
			this.health = health;
			this.damage = damage;
			this.armour = armour;
			this.speed = speed;
			this.tier = tier;
		}

		public String key() {
			return this.key;
		}
	}

	/** On one of the Unlit: their rank's key. Saved, and sent to clients, which call them one of the Unlit ({@link Introductions#what}). */
	static final AttachmentType<String> RANK = AttachmentRegistry.create(JaymosKingdoms.id("unlit_rank"),
		b -> b.persistent(Codec.STRING).syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));
	/** On one of a garrison (people and thralls): the crypt or altar they hold ({@link UnlitCrypts}, its start chunk). Saved. */
	static final AttachmentType<Long> HOLDS = AttachmentRegistry.create(JaymosKingdoms.id("unlit_holds"), b -> b.persistent(Codec.LONG));
	/** On one of a garrison: their post (packed position). Saved. */
	static final AttachmentType<Long> POST = AttachmentRegistry.create(JaymosKingdoms.id("unlit_post"), b -> b.persistent(Codec.LONG));
	/** On whoever holds a crypt's cells: the cells' lock id, whose key they drop when they fall. Saved. */
	static final AttachmentType<Long> KEY = AttachmentRegistry.create(JaymosKingdoms.id("unlit_key"), b -> b.persistent(Codec.LONG));
	/** On a Deacon or the Hierophant: it has rallied. On anyone of them: they have fallen (what they carry is dropped once). Saved. */
	static final AttachmentType<Boolean> RALLIED = AttachmentRegistry.create(JaymosKingdoms.id("unlit_rallied"), b -> b.persistent(Codec.BOOL));
	static final AttachmentType<Boolean> FALLEN = AttachmentRegistry.create(JaymosKingdoms.id("unlit_fallen"), b -> b.persistent(Codec.BOOL));
	/** On the Hierophant: the harm it has learned of each kind ({@link CaptainWays.Cause}), then what it has soaked. Saved. */
	static final AttachmentType<List<Float>> LEARNED = AttachmentRegistry.create(JaymosKingdoms.id("unlit_learned"), b -> b.persistent(Codec.FLOAT.listOf()));
	/** On the Hierophant: when its stagger ends (game time). Saved. */
	static final AttachmentType<Long> STAGGERED = AttachmentRegistry.create(JaymosKingdoms.id("unlit_staggered"), b -> b.persistent(Codec.LONG));
	/** On one of the dead a Gravewright raised: who raised them (UUID), and when they crumble (game time). Saved. */
	static final AttachmentType<String> RAISED_BY = AttachmentRegistry.create(JaymosKingdoms.id("unlit_raised_by"), b -> b.persistent(Codec.STRING));
	static final AttachmentType<Long> RAISED_UNTIL = AttachmentRegistry.create(JaymosKingdoms.id("unlit_raised_until"), b -> b.persistent(Codec.LONG));

	private static final Identifier PACE_ID = JaymosKingdoms.id("unlit_pace");

	/** The sect's people loaded now, and the dead raised by them. */
	private static final Set<Mob> MEN = Collections.newSetFromMap(new WeakHashMap<>());
	private static final Set<Mob> RAISED = Collections.newSetFromMap(new WeakHashMap<>());
	/** A garrison's thralls loaded now (to see them go down: they're counted among those who hold it). */
	private static final Set<Mob> KEPT = Collections.newSetFromMap(new WeakHashMap<>());
	private static final Map<UUID, ServerBossEvent> BARS = new HashMap<>();
	/** A passing player who struck one of them → till when they're fair game (game time). */
	private static final Map<UUID, Long> PROVOKED = new HashMap<>();
	/** One of them → when it last read or raised (game time). */
	private static final Map<Mob, Long> CAST = new WeakHashMap<>();
	/** A passing player → when one of them last let them by with a word (game time). */
	private static final Map<UUID, Long> WAVED = new HashMap<>();
	/** (fight-to-safety f3) One of the dead in a quarrel with the sect (it or one of them struck first) → till when (game time). */
	private static final Map<LivingEntity, Long> QUARREL = new WeakHashMap<>();
	/** How long a quarrel with one of the dead lasts after its last blow (ticks). */
	static final long QUARREL_TICKS = 20L * 60;

	private Unlit() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob m && entity.hasAttached(RANK)) {
				MEN.add(m);
				Rank rank = rank(m);
				if (rank != null) {
					pace(m, rank);
				}
			}
			if (entity instanceof Mob m && entity.hasAttached(RAISED_BY)) {
				RAISED.add(m);
			}
			if (entity instanceof Mob m && entity.hasAttached(HOLDS) && !entity.hasAttached(RANK)) {
				KEPT.add(m);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob m && MEN.remove(m)) {
				dropBar(m);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Unlit::tick);
		// the Hierophant staggered can't strike
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) ->
			!(source.getEntity() instanceof Mob m && source.getDirectEntity() == m && rank(m) == Rank.HIEROPHANT && staggered(m)));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (victim.level() instanceof ServerLevel level) {
				struck(level, victim, source, taken);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Mob m && entity.level() instanceof ServerLevel level && (rank(m) != null || m.hasAttached(HOLDS))) {
				fall(level, m);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MEN.clear();
			RAISED.clear();
			KEPT.clear();
			BARS.clear();
			PROVOKED.clear();
			WAVED.clear();
			QUARREL.clear();
		});
	}

	// ---- who is who ---------------------------------------------------------------------------------------------------

	/** {@code e}'s rank, or null if it isn't one of the Unlit's people. */
	public static @Nullable Rank rank(@Nullable Entity e) {
		String key = e == null ? null : e.getAttached(RANK);
		if (key == null) {
			return null;
		}
		for (Rank r : Rank.values()) {
			if (r.key.equals(key)) {
				return r;
			}
		}
		return Rank.ACOLYTE;
	}

	/** One of the sect's thralls: The Graveyard's corrupted illagers, or the dead a Gravewright raised. */
	public static boolean thrall(@Nullable Entity e) {
		return e instanceof CorruptedIllager || e != null && e.hasAttached(RAISED_BY);
	}

	/** One of the Unlit or their thralls. */
	public static boolean sect(@Nullable Entity e) {
		return e != null && (e.hasAttached(RANK) || thrall(e));
	}

	/** One of the dead that isn't the sect's own: a skeleton, a stray, a zombie and the like, come up of itself. */
	static boolean strangeDead(@Nullable Entity e) {
		return e != null && e.is(EntityTypeTags.UNDEAD) && !sect(e) && !(e instanceof Player);
	}

	/** {@code dead} is in a quarrel with the sect: it, or one of them, struck lately. */
	private static boolean quarrel(LivingEntity dead) {
		Long until = QUARREL.get(dead);
		return until != null && until > dead.level().getGameTime();
	}

	/**
	 * (fight-to-safety f2) One of the sect at home: holding its crypt (not out on a procession). It holds its ground there
	 * to the last, and never falls back ({@link BreakOff}) or flees ({@link Dread}).
	 */
	public static boolean holdsGround(@Nullable Entity e) {
		return e != null && e.hasAttached(RANK) && e.hasAttached(HOLDS) && !UnlitProcessions.member(e);
	}

	/** {@code e}'s side if it is the sect's ({@link Comrades#side}), else null. */
	static @Nullable String side(Entity e) {
		return sect(e) ? SIDE : null;
	}

	/** The Hierophant on its feet (a boss: {@link BossBars#boss}). */
	static boolean hierophant(Entity e) {
		return rank(e) == Rank.HIEROPHANT && !Downed.isDowned(e) && !Boolean.TRUE.equals(e.getAttached(FALLEN));
	}

	/** Outfits for {@code villager} if they are one of the Unlit ({@link Uniforms#outfits}), else null. */
	static @Nullable List<String> outfits(Entity villager) {
		Rank r = rank(villager);
		return r == null ? null : Uniforms.unlit(r.key);
	}

	/**
	 * (d3) A player they let by: malice past {@link Karma#GRUE_AT}, a corrupted power, or sworn to the Ash Whisperer; unless
	 * they struck one of them lately.
	 */
	static boolean passes(Player player) {
		if (provoked(player)) {
			return false;
		}
		return Karma.malice(player) >= Karma.GRUE_AT || PowersCompat.corrupted(player) || Patrons.of(player) == Patron.ASH_WHISPERER;
	}

	private static boolean provoked(Player player) {
		Long until = PROVOKED.get(player.getUUID());
		return until != null && until > player.level().getGameTime();
	}

	/**
	 * (ThrallTargetMixin) The sect and its thralls never go for each other, the downed (they're carried off, not killed),
	 * a captive, or a player they let by ({@link #passes}); nor anyone at a captive of theirs.
	 */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		if (strangeDead(attacker) && sect(target) || sect(attacker) && strangeDead(target)) {
			// (Andy's fight-to-safety picks, f3) the dead and the sect who serve the dead leave each other be, till one strikes
			return !quarrel(sect(attacker) ? target : attacker);
		}
		if (!sect(attacker)) {
			return false;
		}
		if (sect(target) || Downed.isDowned(target) || target.hasAttached(Captives.CAPTIVE)) {
			return true;
		}
		return target instanceof Player p && passes(p);
	}

	// ---- making them ----------------------------------------------------------------------------------------------------

	/** One of the Unlit of {@code rank} at {@code at}, holding {@code holds} from {@code post}: an MCA person of no realm, armed and robed; null if none was made. */
	static @Nullable Villager make(ServerLevel level, Rank rank, BlockPos at, long holds) {
		if (!McaCompat.LOADED) {
			return null;
		}
		Villager v = McaBridge.cordonGuard(level, Vec3.atBottomCenterOf(at));
		if (v == null) {
			return null;
		}
		v.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		v.setAttached(RANK, rank.key);
		v.setAttached(HOLDS, holds);
		v.setAttached(POST, at.asLong());
		base(v, Attributes.MAX_HEALTH, rank.health);
		base(v, Attributes.ATTACK_DAMAGE, rank.damage);
		base(v, Attributes.ARMOR, rank.armour);
		base(v, Attributes.FOLLOW_RANGE, 32.0);
		base(v, Attributes.KNOCKBACK_RESISTANCE, rank == Rank.HIEROPHANT ? 0.8 : 0.15);
		if (rank == Rank.HIEROPHANT) {
			base(v, Attributes.SCALE, HIEROPHANT_SCALE);
		}
		v.setHealth(v.getMaxHealth());
		ItemStack held = switch (rank) {
			case ACOLYTE, BONEREADER -> new ItemStack(TGItems.BONE_DAGGER.get());
			// (a grave-digger's spade: the dead come up the way they went down)
			case GRAVEWRIGHT -> new ItemStack(Items.IRON_SHOVEL);
			case DEACON -> new ItemStack(Items.IRON_SWORD);
			case HIEROPHANT -> new ItemStack(Items.NETHERITE_HOE);
		};
		McaBridge.arm(v, EquipmentSlot.MAINHAND, held);
		v.setDropChance(EquipmentSlot.MAINHAND, rank == Rank.ACOLYTE ? 0.15F : 0.05F);
		if (rank == Rank.BONEREADER) {
			// (the book they read the dead from)
			McaBridge.arm(v, EquipmentSlot.OFFHAND, new ItemStack(Items.BOOK));
			v.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
		}
		if (rank == Rank.DEACON) {
			// (h3) the censer swung before them, dropped with their reading list when they fall
			McaBridge.arm(v, EquipmentSlot.OFFHAND, UnlitRite.censer());
			v.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
		}
		if (rank == Rank.DEACON || rank == Rank.HIEROPHANT) {
			McaBridge.arm(v, EquipmentSlot.CHEST, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
			v.setDropChance(EquipmentSlot.CHEST, 0.0F);
		}
		pace(v, rank);
		McaBridge.dress(v);
		MEN.add(v);
		return v;
	}

	/** A thrall for a garrison: one of The Graveyard's corrupted illagers at {@code at}; null if none was made. */
	static @Nullable Mob thrall(ServerLevel level, EntityType<? extends Mob> type, BlockPos at, long holds) {
		Mob m = type.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (m == null) {
			return null;
		}
		m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		m.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.MOB_SUMMONED, null);
		m.setPersistenceRequired();
		m.setAttached(HOLDS, holds);
		m.setAttached(POST, at.asLong());
		level.addFreshEntity(m);
		KEPT.add(m);
		return m;
	}

	private static void base(LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
		AttributeInstance a = e.getAttribute(attribute);
		if (a != null) {
			a.setBaseValue(value);
		}
	}

	/** The rank's own pace against MCA's walk (kept as each body loads). */
	private static void pace(Mob m, Rank rank) {
		AttributeInstance speed = m.getAttribute(Attributes.MOVEMENT_SPEED);
		double share = rank.speed / Rank.ACOLYTE.speed - 1.0;
		if (speed != null && Math.abs(share) > 0.001) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(PACE_ID, share, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
	}

	// ---- each look ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!RAISED.isEmpty() && server.getTickCount() % 20 == 0) {
			crumbleRaised(server);
		}
		if (!KEPT.isEmpty() && server.getTickCount() % 20 == 10) {
			for (Mob t : new ArrayList<>(KEPT)) {
				if (t.isRemoved() || !(t.level() instanceof ServerLevel level)) {
					KEPT.remove(t);
				} else if (Downed.isDowned(t)) {
					KEPT.remove(t);
					fall(level, t);
				}
			}
		}
		if (MEN.isEmpty()) {
			return;
		}
		for (Mob m : new ArrayList<>(MEN)) {
			if (m.isRemoved() || !(m.level() instanceof ServerLevel level)) {
				MEN.remove(m);
				dropBar(m);
				continue;
			}
			Rank rank = rank(m);
			if (rank == null || !m.isAlive()) {
				continue;
			}
			if (Downed.isDowned(m)) {
				fall(level, m);
				continue;
			}
			if (rank == Rank.HIEROPHANT) {
				hierophantTick(level, m);
			}
			if (rank == Rank.DEACON && (m.tickCount + m.getId()) % 8 == 0) {
				// (the censer's grave-incense)
				float yaw = m.yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD;
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, m.getX() + net.minecraft.util.Mth.cos(yaw) * 0.4,
					m.getY() + 0.9, m.getZ() + net.minecraft.util.Mth.sin(yaw) * 0.4, 1, 0.03, 0.05, 0.03, 0.005);
			}
			if ((m.tickCount + m.getId()) % LOOK_EVERY != 0) {
				continue;
			}
			look(level, m, rank);
		}
	}

	private static void look(ServerLevel level, Mob m, Rank rank) {
		LivingEntity target = Comrades.target(m);
		if (target != null && spares(m, target)) {
			// (one gone down, a captive, or one they let by: they leave them be)
			Comrades.stand(m);
			target = null;
		}
		boolean walking = UnlitProcessions.member(m);
		if (target == null) {
			// (d2) out on a procession they go only for the lone and the drunk, not the whole of a village
			LivingEntity foe = walking ? UnlitProcessions.prey(level, m) : foe(level, m);
			if (foe != null) {
				Comrades.aim(m, foe);
				target = foe;
				if (level.getRandom().nextInt(3) == 0) {
					say(level, m, "spot", SPOT_LINES, Speech.RED);
				}
			}
		}
		if (target != null) {
			long now = level.getGameTime();
			long last = CAST.getOrDefault(m, 0L);
			if (rank == Rank.BONEREADER && now - last >= READ_EVERY && m.distanceTo(target) <= READ_RANGE && m.hasLineOfSight(target)) {
				CAST.put(m, now);
				read(level, m, target);
			} else if ((rank == Rank.GRAVEWRIGHT || rank == Rank.HIEROPHANT) && now - last >= RAISE_EVERY && m.distanceTo(target) <= RAISE_RANGE) {
				CAST.put(m, now);
				raise(level, m, target, rank == Rank.HIEROPHANT ? HIEROPHANT_RAISE_MOST : RAISE_MOST);
			}
			return;
		}
		// nobody to fight: carry off the lone downed, else keep the post
		if (carry(level, m)) {
			return;
		}
		waveBy(level, m);
		if (walking) {
			// (the procession walks them: UnlitProcessions)
			return;
		}
		Long post = m.getAttached(POST);
		if (post != null && m.getNavigation().isDone()) {
			BlockPos home = BlockPos.of(post);
			if (m.distanceToSqr(Vec3.atBottomCenterOf(home)) > POST_KEEP * POST_KEEP) {
				m.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.6);
			}
		}
		if (level.getRandom().nextInt(IDLE_ONE_IN) == 0) {
			if (rank == Rank.DEACON || rank == Rank.HIEROPHANT || rank == Rank.BONEREADER) {
				rite(level, m);
			} else {
				say(level, m, "idle", IDLE_LINES, COLOR);
			}
		}
	}

	/** The nearest one in their way {@code m} can see: a player they don't let by, one of the Cordon, a villager not theirs. */
	private static @Nullable LivingEntity foe(ServerLevel level, Mob m) {
		LivingEntity best = null;
		double bestD = HUNT_RANGE * HUNT_RANGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(HUNT_RANGE), e -> e != m && e.isAlive())) {
			if (!inTheWay(e)) {
				continue;
			}
			double d = e.distanceToSqr(m);
			if (d < bestD && m.hasLineOfSight(e)) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	private static boolean inTheWay(LivingEntity e) {
		if (sect(e) || Downed.isDowned(e) || e.hasAttached(Captives.CAPTIVE) || e.isBaby()) {
			return false;
		}
		if (e instanceof ServerPlayer p) {
			return !p.isCreative() && !p.isSpectator() && !StoryHard.shackled(p) && !passes(p);
		}
		// their rivals (w3), and the living in their way
		return CordonMen.rank(e) != null || e instanceof CordonFolk || e instanceof Villager;
	}

	/** (from {@link Retaliation#struck}) {@code player} struck {@code m}: it goes for them with its own weapon. */
	static void struck(ServerPlayer player, Mob m) {
		provoke(player);
		Comrades.aim(m, player);
	}

	private static void provoke(Player player) {
		PROVOKED.put(player.getUUID(), player.level().getGameTime() + PROVOKED_TICKS);
	}

	/** (d3) A player they let by, near: one of them says so, now and then. */
	private static void waveBy(ServerLevel level, Mob m) {
		long now = level.getGameTime();
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, m.getBoundingBox().inflate(6.0))) {
			if (!p.isSpectator() && passes(p) && now - WAVED.getOrDefault(p.getUUID(), -100000L) > 20L * 120 && m.hasLineOfSight(p)) {
				WAVED.put(p.getUUID(), now);
				m.getLookControl().setLookAt(p);
				Speech.sayTo(level, m, p, Component.translatable("speech.jaymoskingdoms.unlit.pass." + level.getRandom().nextInt(PASS_LINES)), COLOR);
				return;
			}
		}
	}

	/** (d3) {@code m} carries the lone downed near it to its crypt's cells; true while it's about that. */
	private static boolean carry(ServerLevel level, Mob m) {
		Long holds = m.getAttached(HOLDS);
		if (holds == null || !UnlitCrypts.hasCell(level, holds)) {
			return false;
		}
		LivingEntity body = null;
		double bestD = TAKE_SEEK * TAKE_SEEK;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(TAKE_SEEK),
			e -> e.isAlive() && Downed.isDowned(e) && !sect(e) && !e.hasAttached(Captives.CAPTIVE) && (e instanceof ServerPlayer || e instanceof Villager && !e.isBaby()))) {
			double d = e.distanceToSqr(m);
			if (d < bestD && lone(level, e)) {
				body = e;
				bestD = d;
			}
		}
		if (body == null) {
			return false;
		}
		if (m.distanceTo(body) > TAKE_REACH) {
			m.getNavigation().moveTo(body, 0.7);
			return true;
		}
		if (UnlitCrypts.take(level, holds, body)) {
			say(level, m, "take", TAKE_LINES, COLOR);
			// (one taken: a procession turns for home)
			UnlitProcessions.took(m);
		}
		return true;
	}

	/** Nobody of theirs on their feet near {@code body}: no other player up, no guard. */
	private static boolean lone(ServerLevel level, LivingEntity body) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(LONE_RANGE),
			e -> e != body && e.isAlive() && !Downed.isDowned(e) && !sect(e))) {
			if (e instanceof ServerPlayer p && !p.isSpectator() || Downed.isGuard(e)) {
				return false;
			}
		}
		return true;
	}

	// ---- the ranks' ways ------------------------------------------------------------------------------------------------

	/** A Bonereader reads the dead at {@code target}: a line of grave-light, a little harm, slow, weak and marked. */
	private static void read(ServerLevel level, Mob m, LivingEntity target) {
		Fx.bolt(level, m.getEyePosition(), target.getEyePosition(), 0.12F, COLOR, 8);
		level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 0.8F, 0.7F);
		target.hurtServer(level, m.damageSources().indirectMagic(m, m), READ_HARM);
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, READ_SLOW, 1));
		target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, READ_WEAK, 0));
		target.addEffect(new MobEffectInstance(MobEffects.GLOWING, READ_MARK, 0));
		if (level.getRandom().nextInt(3) == 0) {
			rite(level, m);
		}
	}

	/** A Gravewright raises one of the dead by it, bound to it, set on {@code target}; never more than {@code most} at once. */
	private static void raise(ServerLevel level, Mob m, LivingEntity target, int most) {
		String by = m.getUUID().toString();
		int up = 0;
		for (Mob r : RAISED) {
			if (r.isAlive() && by.equals(r.getAttached(RAISED_BY))) {
				up++;
			}
		}
		if (up >= most) {
			return;
		}
		BlockPos at = null;
		for (int i = 0; i < 8 && at == null; i++) {
			BlockPos p = m.blockPosition().offset(level.getRandom().nextInt(5) - 2, 0, level.getRandom().nextInt(5) - 2);
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) {
				at = p;
			}
		}
		if (at == null) {
			return;
		}
		EntityType<? extends Mob> type = level.getRandom().nextBoolean() ? EntityTypes.ZOMBIE : EntityTypes.SKELETON;
		Mob dead = type.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (dead == null) {
			return;
		}
		dead.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, m.getYRot(), 0.0F);
		dead.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.MOB_SUMMONED, null);
		dead.setAttached(RAISED_BY, by);
		dead.setAttached(RAISED_UNTIL, level.getGameTime() + RAISED_TICKS);
		dead.setPersistenceRequired();
		level.addFreshEntity(dead);
		RAISED.add(dead);
		dead.setTarget(target);
		Fx.burst(level, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, COLOR, 1.0F, 14, 0.4, 0.2, 0.4);
		level.playSound(null, at, SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 1.0F, 0.6F);
		rite(level, m);
	}

	/** The dead a Gravewright raised crumble when he falls or goes, or their time is up. */
	private static void crumbleRaised(MinecraftServer server) {
		for (Mob r : new ArrayList<>(RAISED)) {
			if (r.isRemoved() || !(r.level() instanceof ServerLevel level)) {
				RAISED.remove(r);
				continue;
			}
			boolean keep = r.isAlive() && level.getGameTime() < r.getAttachedOrElse(RAISED_UNTIL, 0L);
			if (keep) {
				String by = r.getAttached(RAISED_BY);
				Entity raiser = null;
				try {
					raiser = by == null ? null : level.getEntity(UUID.fromString(by));
				} catch (IllegalArgumentException ignored) {
				}
				keep = raiser instanceof LivingEntity l && l.isAlive() && !Downed.isDowned(l) && r.distanceToSqr(l) < 64.0 * 64.0;
			}
			if (!keep) {
				RAISED.remove(r);
				Fx.burst(level, r.getX(), r.getY(0.5), r.getZ(), 0xD8D2C0, 0.8F, 10, 0.3, 0.5, 0.3);
				level.playSound(null, r.getX(), r.getY(), r.getZ(), SoundEvents.SKELETON_DEATH, SoundSource.HOSTILE, 0.6F, 0.6F);
				r.spawnAtLocation(level, new ItemStack(Items.BONE));
				r.discard();
			}
		}
	}

	/** {@code m} says one of {@code kind}'s lines aloud, in its land's tongue. */
	static void say(ServerLevel level, Mob m, String kind, int lines, int color) {
		Speech.say(level, m, Component.translatable("speech.jaymoskingdoms.unlit." + kind + "." + level.getRandom().nextInt(lines)), color, SAY_RANGE);
	}

	/** (r4) {@code m} speaks a line of their rite, in the Illager tongue: each near hears as much of it as they know. */
	static void rite(ServerLevel level, Mob m) {
		Component words = Component.translatable("speech.jaymoskingdoms.unlit.rite." + level.getRandom().nextInt(RITE_LINES));
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, m.getBoundingBox().inflate(SAY_RANGE))) {
			if (!Deafened.unheard(p, m)) {
				Speech.privately(m, p, IllagerTongue.heard(p, m, words), COLOR);
			}
		}
	}

	// ---- blows and falls ------------------------------------------------------------------------------------------------

	/** A blow landed: a player struck one of the sect (it remembers), or a Deacon or the Hierophant hurt enough to rally. */
	private static void struck(ServerLevel level, LivingEntity victim, DamageSource source, float taken) {
		if (taken > 0.0F && source.getEntity() instanceof LivingEntity by) {
			// (f3) a blow between the sect and one of the dead starts a quarrel between them
			LivingEntity dead = sect(victim) && strangeDead(by) ? by : sect(by) && strangeDead(victim) ? victim : null;
			if (dead != null) {
				QUARREL.put(dead, level.getGameTime() + QUARREL_TICKS);
			}
		}
		if (taken <= 0.0F || !sect(victim)) {
			return;
		}
		if (source.getEntity() instanceof ServerPlayer player && !player.isCreative()) {
			provoke(player);
		}
		if (!(victim instanceof Mob self)) {
			return;
		}
		Rank mine = rank(self);
		if ((mine == Rank.DEACON || mine == Rank.HIEROPHANT) && !Boolean.TRUE.equals(self.getAttached(RALLIED))
			&& self.getHealth() <= self.getMaxHealth() * RALLY_AT) {
			self.setAttached(RALLIED, true);
			Speech.say(level, self, Component.translatable("speech.jaymoskingdoms.unlit.rally"), Speech.RED, 32.0);
			LivingEntity foe = Comrades.target(self);
			for (Mob other : level.getEntitiesOfClass(Mob.class, self.getBoundingBox().inflate(RALLY_RANGE), o -> o.isAlive() && sect(o))) {
				other.addEffect(new MobEffectInstance(MobEffects.STRENGTH, RALLY_TICKS, 0));
				if (foe != null && Comrades.target(other) == null) {
					Comrades.aim(other, foe);
				}
			}
		}
	}

	/** {@code m} has gone down or died: what it carries is dropped, its garrison is one fewer; once. */
	private static void fall(ServerLevel level, Mob m) {
		dropBar(m);
		if (Boolean.TRUE.equals(m.getAttached(FALLEN))) {
			return;
		}
		m.setAttached(FALLEN, true);
		Long holds = m.getAttached(HOLDS);
		if (holds != null && !UnlitProcessions.member(m)) {
			UnlitCrypts.fell(level, holds, m.getUUID());
		}
		Long key = m.getAttached(KEY);
		if (key != null) {
			m.spawnAtLocation(level, UnlitCrypts.key(key));
		}
		Rank rank = rank(m);
		if (rank == Rank.ACOLYTE && level.getRandom().nextFloat() < PAGE_CHANCE) {
			m.spawnAtLocation(level, DiaryPageItem.of(TGItems.DIARY_PAGE.get(), PAGE));
		}
		if (rank == Rank.BONEREADER) {
			m.spawnAtLocation(level, notes(level.getRandom().nextInt(NOTES)));
		}
		if (rank == Rank.DEACON) {
			// (h1, h3) the reading list that leads to the rite, and the censer
			m.spawnAtLocation(level, UnlitRite.list(holds == null ? 0L : holds));
			m.spawnAtLocation(level, UnlitRite.censer());
		}
	}

	/** (h3) A Bonereader's stolen notes: a scholar's pages, taken with the scholar. */
	static ItemStack notes(int which) {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> pages = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			pages.add(Filterable.passThrough(Component.translatable("book.jaymoskingdoms.unlit_notes." + which + "." + i)));
		}
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Stolen notes"), "?", 1, pages, true));
		return book;
	}

	// ---- the Hierophant ---------------------------------------------------------------------------------------------------

	private static void hierophantTick(ServerLevel level, Mob m) {
		if (staggered(m)) {
			m.getNavigation().stop();
			if (m.tickCount % 10 == 0) {
				level.sendParticles(Fx.spark(COLOR, 1.0F), m.getX(), m.getY(0.7), m.getZ(), 4, 0.4, 0.5, 0.4, 0.05);
			}
		}
		if (m.tickCount % 10 == 0) {
			ServerBossEvent bar = BARS.computeIfAbsent(m.getUUID(), id -> new ServerBossEvent(id,
				Component.translatable("entity.jaymoskingdoms.unlit_hierophant"), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10));
			bar.setProgress(m.getHealth() / m.getMaxHealth());
			BossBars.show(level, m, bar);
		}
	}

	private static void dropBar(Mob m) {
		ServerBossEvent bar = BARS.remove(m.getUUID());
		if (bar != null) {
			bar.removeAllPlayers();
		}
	}

	static boolean staggered(Mob m) {
		return m.level().getGameTime() < m.getAttachedOrElse(STAGGERED, 0L);
	}

	/**
	 * ({@code LivingEntityHurtMixin}) The harm the Hierophant lets through of a blow, learnt as the Cordon's Arbiter learns
	 * ({@link CordonMen#taken}): each kind dealt it is taken less and less; what it soaks builds to an overload that bursts
	 * and staggers it, and staggered it takes the more. Anyone else's harm is left as it is.
	 */
	public static float taken(LivingEntity self, DamageSource source, float damage) {
		if (!(self instanceof Mob m) || !(m.level() instanceof ServerLevel level) || rank(m) != Rank.HIEROPHANT || damage <= 0.0F) {
			return damage;
		}
		if (staggered(m)) {
			return damage * CordonFolk.STAGGERED_TAKEN;
		}
		CaptainWays.Cause cause = CaptainWays.cause(source);
		if (cause == null) {
			return damage;
		}
		int kinds = CaptainWays.Cause.values().length;
		List<Float> saved = m.getAttachedOrElse(LEARNED, List.of());
		float[] learned = new float[kinds + 1];
		for (int i = 0; i < Math.min(saved.size(), learned.length); i++) {
			learned[i] = saved.get(i);
		}
		int i = cause.ordinal();
		float resist = CordonFolk.MOST_RESIST * Math.min(1.0F, learned[i] / CordonFolk.LEARN_FULL);
		float through = damage * (1.0F - resist);
		boolean knewIt = learned[i] >= CordonFolk.LEARN_FULL;
		learned[i] += damage;
		learned[kinds] += damage - through;
		if (!knewIt && learned[i] >= CordonFolk.LEARN_FULL) {
			Speech.say(level, m, Component.translatable("speech.jaymoskingdoms.unlit.learned." + cause.name().toLowerCase(java.util.Locale.ROOT)),
				Speech.RED, 32.0);
		}
		if (learned[kinds] >= CordonFolk.OVERLOAD_AT) {
			m.removeAttached(LEARNED);
			overload(level, m);
			return through;
		}
		List<Float> next = new ArrayList<>(learned.length);
		for (float f : learned) {
			next.add(f);
		}
		m.setAttached(LEARNED, next);
		return through;
	}

	/** Too much learned and held: it bursts, staggers and forgets. */
	private static void overload(ServerLevel level, Mob m) {
		m.setAttached(STAGGERED, level.getGameTime() + CordonFolk.STAGGER_TICKS);
		m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CordonFolk.STAGGER_TICKS, 5, false, false));
		Vec3 at = m.position().add(0.0, m.getBbHeight() * 0.5, 0.0);
		Fx.blast(level, at, CordonFolk.BURST_RANGE, COLOR);
		level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.2F, 0.6F);
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(CordonFolk.BURST_RANGE),
			e -> e != m && e.isAlive() && !sect(e))) {
			near.hurtServer(level, m.damageSources().indirectMagic(m, m), CordonFolk.BURST_HARM);
			Vec3 away = near.position().subtract(m.position()).multiply(1.0, 0.0, 1.0).normalize().scale(1.2);
			near.push(away.x, 0.4, away.z);
			near.syncVelocity = true;
		}
		Speech.say(level, m, Component.translatable("speech.jaymoskingdoms.unlit.overload"), Speech.RED, 32.0);
	}
}
