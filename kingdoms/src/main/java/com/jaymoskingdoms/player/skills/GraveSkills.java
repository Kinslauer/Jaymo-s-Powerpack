package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.Climate;
import com.jaymoskingdoms.Concentration;
import com.jaymoskingdoms.ForbiddenArts;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Hemomancy;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Necromancy;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Restoration;
import com.jaymoskingdoms.Sorcery;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.night.undead.RisenBodies;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.night.vampires.NightGifts;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.world.hunters.MonsterKinds;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The grave knight's perks and skills (RPG classes patch 6, docs/RpgClasses-Plan.md "rpg-classes-6", rows K3 to K10 and K12), on
 * the road {@link GraveKnight} opens. Each active move is a perk of the branch that, once learned, puts its skill on the RPG Series'
 * skill bar (Spell Engine, one more spell source: {@code jaymoskingdoms:grave_<skill>}, delivered here), as the Brute's
 * ({@link BruteSkills}) and the Monk's Way of Force ({@link ForceSkills}) are. They show and go only with a sword or an axe in hand
 * ({@link GraveArms#blade}; the bar is given to them as to the weapon forms, {@code SpellContainerSourceMixin}), and need no words
 * and no free hand ({@link SpellParts#engineBlocked}). The path's harm grows with its carved blade and plate ({@link GraveArms#power}).
 * <ul>
 * <li><b>Sanguine Blow</b> (K3, blood): a blow {@link #HEARTBLOW_BLOW} times your attack on the foe in front that heals you
 * {@link #HEARTBLOW_HEAL} of your greatest health, or gives that as absorption (for {@link #WARD_TICKS} ticks) when you are whole.</li>
 * <li><b>Bloodtide</b> (K4, blood): every foe within {@link #TIDE_RANGE} blocks bleeds (a cut, Jaymo's Powers' bleeding), but the
 * bloodless (bones, golems, slimes, spirits: whatever Powers' blood says has none, {@link PowersCompat#bloodColour}) are spared. And
 * from then on your blows on the bleeding heal you {@link #TIDE_HEAL} of the harm they do.</li>
 * <li><b>Bone Rend</b> (K5, blood): a rending blow ({@link #REND_BLOW} times your attack) that gives {@link #REND_STACKS} bone guards,
 * {@link #BONE_MOST} at most, for {@link #BONE_TICKS} ticks. Each takes {@link #BONE_GUARD} off the harm you take, and a hit
 * breaks one. They circle you as pale motes.</li>
 * <li><b>Grave Call</b> (K6): a shout. Every foe within {@link #CALL_RANGE} blocks must come at you for {@link #CALL_TICKS} ticks,
 * and their blows on you land {@link #CALL_HARM} as hard.</li>
 * <li><b>Grave Grasp</b> (K7): a dark beam to the foe you look at, up to {@link #GRIP_REACH} blocks; it is pulled to you (the great
 * foes only slowed) and slowed. Nothing is thrown.</li>
 * <li><b>Sick Steel</b> (K8, plague): each blow of yours leaves a sickness on the foe for {@link #SICK_TICKS} ticks, one it hasn't
 * got, at random: weakness (its blows {@link #WEAK_SHARE} weaker, a modifier of our own), the blight (no healing,
 * {@link Necromancy#blight}) or rot ({@link #ROT_HARM} death harm every {@link #ROT_EVERY} ticks). The skill, <b>Plague Burst</b>,
 * pops every sickness you left on the foes within {@link #BURST_RANGE} blocks for {@link #BURST_HARM} death harm each, and one of
 * each foe's sicknesses spreads to the foes within {@link #SPREAD_RANGE} blocks of it. It is a forbidden art
 * ({@link ForbiddenArts#cast}): it leaves corruption, and where a realm's folk see it, it is a crime.</li>
 * <li><b>Rime</b> (K9, frost): <b>Rime Blow</b>, a crushing blow ({@link #RIME_BLOW} times your attack) that freezes the foe for
 * {@link #FREEZE_TICKS} ticks (held still and rimed; the great foes shrug it off); a blow of yours on a frozen foe throws ice shards
 * (magic, nothing thrown) at up to {@link #SHARD_MOST} other foes within {@link #SHARD_RANGE} blocks of it; and <b>Winter's
 * Breath</b>, a cone of cold {@link #BREATH_RANGE} blocks long that chills, slows and harms.</li>
 * <li><b>Grave Cold</b> (K10, frost): a killing cold round you: every second each foe within {@link #COLD_RANGE} blocks takes
 * {@link #COLD_HARM} cold harm, with a {@link #COLD_FREEZE} chance to freeze. It is held ({@link Concentration}): pressed once it
 * starts, pressed again it ends; a hard blow may break it, and another held working ends it. It lasts {@link #COLD_MOST} ticks at most.</li>
 * <li><b>Ghoul's Night</b> (K12): the foe you felled last (within {@link #GHOUL_RECENT} ticks and {@link #GHOUL_REACH} blocks), or a
 * body lying where you look (Jaymo's Kitchen's), rises as your ghoul ({@link Thralls}: a people's dead as the undead, the rest as a
 * zombie) until the next dawn. One at a time. It is necromancy ({@link ForbiddenArts#cast}).</li>
 * </ul>
 */
public final class GraveSkills {
	/** How near the foe in front must be for a blow (blocks). */
	static final double REACH = 4.0;
	/** Sanguine Blow: the blow (times your attack), the share of greatest health it heals, how long its absorption lasts (ticks). */
	static final float HEARTBLOW_BLOW = 1.5F, HEARTBLOW_HEAL = 0.1F;
	static final int WARD_TICKS = 20 * 20;
	/** Bloodtide: its reach (blocks), and the share of a blow's harm on the bleeding that heals you. */
	static final double TIDE_RANGE = 8.0;
	static final float TIDE_HEAL = 0.1F;
	/** Bone Rend: the blow, the guards it gives, the most at once, what each takes off a hit, how long they last (ticks). */
	static final float REND_BLOW = 1.2F, BONE_GUARD = 0.1F;
	static final int REND_STACKS = 3, BONE_MOST = 4, BONE_TICKS = 20 * 30;
	/** Grave Call: its reach (blocks), how long the foes must come at you (ticks), how hard their blows on you land. */
	static final double CALL_RANGE = 10.0;
	static final int CALL_TICKS = 20 * 6;
	static final float CALL_HARM = 0.8F;
	/** Grave Grasp: its reach, how near the foe is left (blocks), the pull's lift, how many blocks each unit of speed carries in the air. */
	static final double GRIP_REACH = 16.0, GRIP_CLOSEST = 1.5, GRIP_LIFT = 0.42, GRIP_FLIGHT = 9.0;
	/** Grave Grasp: the slow (ticks, strength). */
	static final int GRIP_SLOW_TICKS = 20 * 3, GRIP_SLOW = 1;
	/** Sick Steel: how long a sickness lasts (ticks), weakness's share off the foe's blows, rot's harm and how often (ticks). */
	static final int SICK_TICKS = 20 * 10, ROT_EVERY = 40;
	static final double WEAK_SHARE = -0.3;
	static final float ROT_HARM = 1.0F;
	/** Plague Burst: its reach, each popped sickness's harm, how far a sickness spreads from a popped foe (blocks). */
	static final double BURST_RANGE = 8.0, SPREAD_RANGE = 4.0;
	static final float BURST_HARM = 3.0F;
	/** Rime Blow: the blow, how long it freezes (ticks). Shards: their reach from the frozen foe, how many, their harm, how often one foe throws them (ticks). */
	static final float RIME_BLOW = 1.3F, SHARD_HARM = 3.0F;
	static final int FREEZE_TICKS = 40, SHARD_MOST = 3, SHARD_EVERY = 10;
	static final double SHARD_RANGE = 5.0;
	/** Winter's Breath: its length (blocks), its cone (the dot of the look), its harm, its chill and slow (ticks). */
	static final double BREATH_RANGE = 6.0, BREATH_COS = 0.7;
	static final float BREATH_HARM = 4.0F;
	static final int BREATH_CHILL = 60, BREATH_SLOW_TICKS = 60;
	/** Grave Cold: its reach (blocks), its harm a second, the chance a second to freeze, the longest it is held, how often it bites (ticks). */
	static final double COLD_RANGE = 6.0;
	static final float COLD_HARM = 1.5F, COLD_FREEZE = 0.08F;
	static final int COLD_MOST = 20 * 60, COLD_EVERY = 20;
	/** Grave Cold's bar wait when it ends without a press (broken, run out), as its spell's own (ticks). */
	static final int COLD_WAIT = 20 * 30;
	/** Ghoul's Night: how recently the foe fell (ticks), how near it lay (blocks), how far a body may lie where you look (blocks). */
	static final int GHOUL_RECENT = 20 * 30;
	static final double GHOUL_REACH = 16.0, BODY_REACH = 8.0;
	/** A day (ticks); dawn is its start. */
	static final long DAY = 24000L;
	/** The bone guards' pale colour. */
	static final int BONE = 0xE8E0C8;
	/** The bar's spells: {@code jaymoskingdoms:grave_<skill>}. */
	static final String PREFIX = "grave_";
	static final String HEARTBLOW_SKILL = "heartblow", TIDE_SKILL = "bloodtide", REND_SKILL = "bone_rend", CALL_SKILL = "call", GRIP_SKILL = "grip",
		BURST_SKILL = "plague_burst", RIME_SKILL = "rime_blow", BREATH_SKILL = "winter_breath", COLD_SKILL = "cold", GHOUL_SKILL = "ghoul";
	static final List<String> SKILLS = List.of(HEARTBLOW_SKILL, TIDE_SKILL, REND_SKILL, RIME_SKILL, BREATH_SKILL, COLD_SKILL, BURST_SKILL,
		CALL_SKILL, GRIP_SKILL, GHOUL_SKILL);
	/** The source's name in Spell Engine's list, and the custom delivery every skill names. */
	static final String SOURCE = "jaymoskingdoms_grave";
	static final Identifier HANDLER = JaymosKingdoms.id("grave_skill");
	/** Grave Cold's name as a held working ({@link Concentration}). */
	static final String COLD_HELD = "grave_cold";
	/** The modifier ids: Sanguine Blow's room for absorption, Sick Steel's weakness. */
	static final String WARD_ID = "grave_heartblow";
	static final Identifier WEAK_ID = JaymosKingdoms.id("grave_weakness");

	/** A sickness Sick Steel leaves. */
	enum Sickness {
		WEAKNESS, BLIGHT, ROT
	}

	/** The sicknesses one knight left on a foe: until when each (game time), and the next rot. */
	private static final class Sick {
		final UUID by;
		final Map<Sickness, Long> until = new EnumMap<>(Sickness.class);
		long nextRot;

		Sick(UUID by) {
			this.by = by;
		}
	}

	/** Sanguine Blow's absorption: what is left of it, and until when. */
	private static final class Ward {
		float left;
		final long until;

		Ward(float left, long until) {
			this.left = left;
			this.until = until;
		}
	}

	/** Bone guards: how many, until when. */
	private static final class Bones {
		int stacks;
		long until;
	}

	/** A taunt: at whom, until when. */
	private record Taunt(UUID knight, long until) {
	}

	/** A foe felled: what it was, where, in which world, when. */
	private record Felled(EntityType<?> type, Vec3 at, ResourceKey<Level> world, long when) {
	}

	/**
	 * A ghoul: the risen (the copy of it loaded last: a chunk unloaded and loaded again makes a new one), and the day (game day
	 * count) at whose dawn it falls.
	 */
	private static final class Ghoul {
		Mob mob;
		final long dawnDay;

		Ghoul(Mob mob, long dawnDay) {
			this.mob = mob;
			this.dawnDay = dawnDay;
		}

		/** Still in the world: loaded and standing, or only put away with its chunk (it comes back when that loads). */
		boolean standing() {
			Entity.RemovalReason why = this.mob.getRemovalReason();
			return why == null ? this.mob.isAlive() : !why.shouldDestroy();
		}

		/** Loaded now and past its dawn (a night slept through counts). */
		boolean dawned() {
			return !this.mob.isRemoved() && this.mob.level() instanceof ServerLevel level
				&& Math.floorDiv(level.getOverworldClockTime(), DAY) >= this.dawnDay;
		}
	}

	private static final Map<UUID, Ward> WARDS = new HashMap<>();
	private static final Map<UUID, Bones> BONES = new HashMap<>();
	private static final Map<Mob, Taunt> TAUNTS = new WeakHashMap<>();
	private static final Map<LivingEntity, Sick> SICK = new WeakHashMap<>();
	private static final Map<LivingEntity, Long> FROZEN = new WeakHashMap<>(), SHARDED = new WeakHashMap<>();
	private static final Map<UUID, Long> COLDS = new HashMap<>();
	private static final Map<UUID, Felled> FELLED = new HashMap<>();
	private static final Map<UUID, Ghoul> GHOULS = new HashMap<>();
	/** Ghouls past their dawn that were put away with their chunk before it came: each crumbles when it loads. */
	private static final List<Ghoul> LATE = new ArrayList<>();
	/** While true, one of the skills' own blows is landing (its blow counts for the passives, though it is {@link CombatArts#strike}'s). */
	private static boolean ours;
	/** Whether Spell Engine is here (its classes are only touched then). */
	private static boolean engine;

	private GraveSkills() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GraveSkills::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(GraveSkills::damaged);
		ServerLivingEntityEvents.AFTER_DEATH.register(GraveSkills::died);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player));
		// a ghoul whose chunk loads again is a new copy of it: the dawn still finds it
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && (!GHOULS.isEmpty() || !LATE.isEmpty())) {
				for (Ghoul g : GHOULS.values()) {
					if (g.mob != mob && g.mob.getUUID().equals(mob.getUUID())) {
						g.mob = mob;
					}
				}
				for (Ghoul g : LATE) {
					if (g.mob != mob && g.mob.getUUID().equals(mob.getUUID())) {
						g.mob = mob;
					}
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WARDS.clear();
			BONES.clear();
			TAUNTS.clear();
			SICK.clear();
			FROZEN.clear();
			SHARDED.clear();
			COLDS.clear();
			FELLED.clear();
			GHOULS.clear();
			LATE.clear();
		});
		if (FabricLoader.getInstance().isModLoaded("spell_engine")) {
			engine = true;
			Hooks.init();
		}
	}

	private static void forget(ServerPlayer player) {
		UUID id = player.getUUID();
		Ward ward = WARDS.remove(id);
		if (ward != null) {
			player.setAbsorptionAmount(Math.max(0.0F, player.getAbsorptionAmount() - Math.min(ward.left, player.getAbsorptionAmount())));
			Skills.modifier(player, Attributes.MAX_ABSORPTION, WARD_ID, 0.0, AttributeModifier.Operation.ADD_VALUE);
		}
		BONES.remove(id);
		// (Grave Cold ends with them, the held working too, so a stale hold can't end the next one they begin)
		coldEnd(player, false);
		FELLED.remove(id);
	}

	// ---- the bar ----------------------------------------------------------------------------------------------------------

	/** The skill a spell id stands for ({@code jaymoskingdoms:grave_<skill>}), or null. */
	static @Nullable String skillOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(PREFIX)) {
			return null;
		}
		String name = spell.getPath().substring(PREFIX.length());
		return SKILLS.contains(name) ? name : null;
	}

	/** Whether {@code spell} is one of the grave knight's skills (martial: no words or free hand asked, {@link SpellParts#engineBlocked}). */
	public static boolean ours(@Nullable Identifier spell) {
		return skillOf(spell) != null;
	}

	/** The branch perk that teaches {@code skill}. */
	private static String perkOf(String skill) {
		return switch (skill) {
			case HEARTBLOW_SKILL -> GraveKnight.HEARTBLOW;
			case TIDE_SKILL -> GraveKnight.BLOODTIDE;
			case REND_SKILL -> GraveKnight.BONE_REND;
			case CALL_SKILL -> GraveKnight.CALL;
			case GRIP_SKILL -> GraveKnight.GRIP;
			case BURST_SKILL -> GraveKnight.PESTILENCE;
			case RIME_SKILL, BREATH_SKILL -> GraveKnight.RIME;
			case COLD_SKILL -> GraveKnight.COLD;
			default -> GraveKnight.GHOUL;
		};
	}

	/** The skills on {@code player}'s bar (both sides): each one learned, while a sword or an axe is in hand. */
	public static List<String> spells(Player player) {
		List<String> out = new ArrayList<>();
		if (!GraveKnight.sworn(player) || !GraveArms.blade(player.getMainHandItem())) {
			return out;
		}
		for (String skill : SKILLS) {
			if (GraveKnight.has(player, perkOf(skill))) {
				out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + skill);
			}
		}
		return out;
	}

	/** Casts {@code skill}: false when it can't go, or only begins (the bar's wait doesn't start). */
	static boolean cast(ServerPlayer knight, String skill) {
		if (!GraveKnight.has(knight, perkOf(skill)) || !knight.isAlive() || !(knight.level() instanceof ServerLevel level)) {
			return false;
		}
		if (!GraveArms.blade(knight.getMainHandItem())) {
			GraveKnight.tell(knight, "message.jaymoskingdoms.grave.blade");
			return false;
		}
		return switch (skill) {
			case HEARTBLOW_SKILL -> heartblow(level, knight);
			case TIDE_SKILL -> bloodtide(level, knight);
			case REND_SKILL -> boneRend(level, knight);
			case CALL_SKILL -> call(level, knight);
			case GRIP_SKILL -> grip(level, knight);
			case BURST_SKILL -> burst(level, knight);
			case RIME_SKILL -> rimeBlow(level, knight);
			case BREATH_SKILL -> breath(level, knight);
			case COLD_SKILL -> cold(level, knight);
			default -> ghoul(level, knight);
		};
	}

	// ---- the blows --------------------------------------------------------------------------------------------------------

	/** The foe in front of {@code knight} within {@code reach}, or null (told so). */
	private static @Nullable LivingEntity foe(ServerPlayer knight, double reach) {
		LivingEntity foe = ArtKeys.sight(knight, reach, e -> !ArtKeys.mine(knight, e));
		if (foe == null) {
			ArtKeys.refuse(knight, "no_foe");
		}
		return foe;
	}

	private static float attack(ServerPlayer knight) {
		return (float) knight.getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	/** One of the skills' blows, {@code amount} on {@code foe} through the hurt time: whether it landed. */
	private static boolean blow(ServerLevel level, ServerPlayer knight, LivingEntity foe, float amount) {
		float before = foe.getHealth() + foe.getAbsorptionAmount();
		knight.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		ours = true;
		try {
			CombatArts.strike(level, knight, foe, amount);
		} finally {
			ours = false;
		}
		return !foe.isAlive() || foe.getHealth() + foe.getAbsorptionAmount() < before;
	}

	// ---- blood: Sanguine Blow, Bloodtide, Bone Rend -----------------------------------------------------------------------------

	private static boolean heartblow(ServerLevel level, ServerPlayer knight) {
		LivingEntity foe = foe(knight, REACH);
		if (foe == null) {
			return false;
		}
		Vec3 at = foe.getBoundingBox().getCenter();
		level.sendParticles(PowersCompat.blood(GraveKnight.BLOOD_RED, 1.3F), at.x, at.y, at.z, 14, 0.3, 0.3, 0.3, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F, 0.8F);
		if (!blow(level, knight, foe, attack(knight) * HEARTBLOW_BLOW * GraveArms.power(knight))) {
			return true;
		}
		float heal = knight.getMaxHealth() * HEARTBLOW_HEAL;
		if (knight.getHealth() >= knight.getMaxHealth() - 0.01F) {
			ward(knight, heal, level.getGameTime() + WARD_TICKS);
		} else {
			knight.heal(heal);
		}
		Hemomancy.rise(level, at, knight);
		Fx.ring(level, knight.position().add(0.0, 0.1, 0.0), 1.0F, GraveKnight.BLOOD_RED);
		return true;
	}

	/** Sanguine Blow's absorption at full health: {@code amount} (with the room for it) until {@code until}; a fresh one replaces the old. */
	private static void ward(ServerPlayer knight, float amount, long until) {
		Ward old = WARDS.remove(knight.getUUID());
		float had = old == null ? 0.0F : Math.min(old.left, knight.getAbsorptionAmount());
		knight.setAbsorptionAmount(Math.max(0.0F, knight.getAbsorptionAmount() - had));
		Skills.modifier(knight, Attributes.MAX_ABSORPTION, WARD_ID, amount, AttributeModifier.Operation.ADD_VALUE);
		knight.setAbsorptionAmount(knight.getAbsorptionAmount() + amount);
		WARDS.put(knight.getUUID(), new Ward(amount, until));
	}

	private static boolean bloodtide(ServerLevel level, ServerPlayer knight) {
		for (LivingEntity foe : CombatArts.foes(level, knight, knight.getBoundingBox().inflate(TIDE_RANGE))) {
			// the bloodless (bones, golems, slimes, spirits) are spared: they have nothing to bleed
			if (foe.distanceTo(knight) > TIDE_RANGE || PowersCompat.bloodColour(foe) < 0) {
				continue;
			}
			if (PowersCompat.cut(foe)) {
				Hemomancy.splash(level, foe, 8);
			}
		}
		Fx.ring(level, knight.position().add(0.0, 0.1, 0.0), (float) TIDE_RANGE, GraveKnight.BLOOD_RED);
		Fx.blast(level, knight.position().add(0.0, 1.0, 0.0), 1.5F, Hemomancy.CRIMSON);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.4F, 0.6F);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, SoundSource.PLAYERS, 1.0F, 0.5F);
		return true;
	}

	private static boolean boneRend(ServerLevel level, ServerPlayer knight) {
		LivingEntity foe = foe(knight, REACH);
		if (foe == null) {
			return false;
		}
		if (!blow(level, knight, foe, attack(knight) * REND_BLOW * GraveArms.power(knight))) {
			return true;
		}
		Bones bones = BONES.computeIfAbsent(knight.getUUID(), id -> new Bones());
		bones.stacks = Math.min(BONE_MOST, bones.stacks + REND_STACKS);
		bones.until = level.getGameTime() + BONE_TICKS;
		Vec3 at = foe.getBoundingBox().getCenter();
		level.sendParticles(Fx.mote(BONE, 0.8F), at.x, at.y, at.z, 12, 0.3, 0.3, 0.3, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.BONE_BLOCK_PLACE, SoundSource.PLAYERS, 1.0F, 0.8F);
		return true;
	}

	/** {@code knight}'s bone guards now (0 when none). */
	static int bones(Player knight) {
		Bones b = BONES.get(knight.getUUID());
		return b == null || b.until <= knight.level().getGameTime() ? 0 : b.stacks;
	}

	// ---- Grave Call, Grave Grasp -------------------------------------------------------------------------------------------

	private static boolean call(ServerLevel level, ServerPlayer knight) {
		long until = level.getGameTime() + CALL_TICKS;
		int called = 0;
		for (LivingEntity foe : CombatArts.foes(level, knight, knight.getBoundingBox().inflate(CALL_RANGE))) {
			if (foe instanceof Mob mob && foe.distanceTo(knight) <= CALL_RANGE) {
				TAUNTS.put(mob, new Taunt(knight.getUUID(), until));
				mob.setTarget(knight);
				Fx.stroke(level, knight.getEyePosition(), mob.getEyePosition(), 0.05F, GraveKnight.GRAVE);
				called++;
			}
		}
		if (called == 0) {
			ArtKeys.refuse(knight, "no_foe");
			return false;
		}
		Fx.ring(level, knight.position().add(0.0, 0.1, 0.0), (float) CALL_RANGE, GraveKnight.GRAVE);
		Fx.wave(level, knight.position().add(0.0, 1.2, 0.0), knight.getLookAngle(), CALL_RANGE * 0.5, 2.5F, GraveKnight.DEATH, 10);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.5F, 0.7F);
		return true;
	}

	private static boolean grip(ServerLevel level, ServerPlayer knight) {
		LivingEntity foe = foe(knight, GRIP_REACH);
		if (foe == null) {
			return false;
		}
		Vec3 hand = knight.getEyePosition().add(knight.getLookAngle().scale(0.6)).add(0.0, -0.4, 0.0);
		Fx.beam(level, hand, foe.getBoundingBox().getCenter(), 0.07F, GraveKnight.DEATH, 10);
		Vec3 to = knight.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
		double d = to.length();
		if (!Legendary.boss(foe) && d > GRIP_CLOSEST) {
			Vec3 pull = to.scale(1.0 / d).scale((d - GRIP_CLOSEST) / GRIP_FLIGHT);
			Vec3 v = new Vec3(pull.x, GRIP_LIFT, pull.z);
			if (foe instanceof ServerPlayer other) {
				NightGifts.push(other, v);
			} else {
				foe.setDeltaMovement(v);
				foe.needsSync = true;
			}
		}
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, GRIP_SLOW_TICKS, GRIP_SLOW), knight);
		level.sendParticles(ParticleTypes.SOUL, foe.getX(), foe.getY(0.6), foe.getZ(), 10, 0.3, 0.4, 0.3, 0.03);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.PLAYERS, 0.6F, 1.4F);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	// ---- plague: Sick Steel, Plague Burst -------------------------------------------------------------------------------------

	/** One of {@code knight}'s blows lands on {@code foe}: a sickness it hasn't got from them, at random. */
	private static void sicken(ServerLevel level, ServerPlayer knight, LivingEntity foe) {
		Sick sick = SICK.get(foe);
		if (sick == null || !sick.by.equals(knight.getUUID())) {
			if (sick != null) {
				clear(foe, sick);
			}
			sick = new Sick(knight.getUUID());
			SICK.put(foe, sick);
		}
		long now = level.getGameTime();
		List<Sickness> free = new ArrayList<>();
		for (Sickness s : Sickness.values()) {
			if (sick.until.getOrDefault(s, 0L) <= now && !(s == Sickness.BLIGHT && Restoration.undead(foe))) {
				free.add(s);
			}
		}
		if (free.isEmpty()) {
			return;
		}
		give(foe, sick, free.get(knight.getRandom().nextInt(free.size())), now);
		level.sendParticles(Fx.miasma(GraveKnight.PLAGUE_GREEN, 0.9F), foe.getX(), foe.getY(0.6), foe.getZ(), 6, 0.3, 0.4, 0.3, 0.01);
	}

	/** {@code s} on {@code foe} for {@link #SICK_TICKS}, as {@code sick}'s. */
	private static void give(LivingEntity foe, Sick sick, Sickness s, long now) {
		sick.until.put(s, now + SICK_TICKS);
		switch (s) {
			case WEAKNESS -> {
				AttributeInstance blows = foe.getAttribute(Attributes.ATTACK_DAMAGE);
				if (blows != null) {
					blows.addOrUpdateTransientModifier(new AttributeModifier(WEAK_ID, WEAK_SHARE, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				}
			}
			case BLIGHT -> Necromancy.blight(foe, SICK_TICKS);
			case ROT -> sick.nextRot = now + ROT_EVERY;
		}
	}

	/** {@code sick} is gone from {@code foe}: the weakness (our own modifier) comes off; the blight runs out by itself. */
	private static void clear(LivingEntity foe, Sick sick) {
		if (sick.until.containsKey(Sickness.WEAKNESS)) {
			AttributeInstance blows = foe.getAttribute(Attributes.ATTACK_DAMAGE);
			if (blows != null) {
				blows.removeModifier(WEAK_ID);
			}
		}
		sick.until.clear();
	}

	/** The sicknesses {@code knight} left on {@code foe} now. */
	private static List<Sickness> sicknesses(LivingEntity foe, ServerPlayer knight, long now) {
		Sick sick = SICK.get(foe);
		List<Sickness> out = new ArrayList<>();
		if (sick != null && sick.by.equals(knight.getUUID())) {
			for (Map.Entry<Sickness, Long> e : sick.until.entrySet()) {
				if (e.getValue() > now) {
					out.add(e.getKey());
				}
			}
		}
		return out;
	}

	private static boolean burst(ServerLevel level, ServerPlayer knight) {
		long now = level.getGameTime();
		Map<LivingEntity, List<Sickness>> popped = new HashMap<>();
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, knight.getBoundingBox().inflate(BURST_RANGE),
			e -> e != knight && e.isAlive() && e.distanceTo(knight) <= BURST_RANGE)) {
			List<Sickness> on = sicknesses(foe, knight, now);
			if (!on.isEmpty()) {
				popped.put(foe, on);
			}
		}
		if (popped.isEmpty()) {
			GraveKnight.tell(knight, "message.jaymoskingdoms.grave.no_sick");
			return false;
		}
		if (ForbiddenArts.stayed(knight)) {
			return false;
		}
		float power = GraveArms.power(knight);
		for (Map.Entry<LivingEntity, List<Sickness>> e : popped.entrySet()) {
			LivingEntity foe = e.getKey();
			Sick sick = SICK.remove(foe);
			if (sick != null) {
				clear(foe, sick);
			}
			Vec3 at = foe.getBoundingBox().getCenter();
			Fx.blast(level, at, 1.0F + 0.3F * e.getValue().size(), GraveKnight.PLAGUE_GREEN);
			level.sendParticles(Fx.miasma(GraveKnight.PLAGUE_GREEN, 1.3F), at.x, at.y, at.z, 12, 0.4, 0.4, 0.4, 0.02);
			GraveKnight.sideHarm(level, knight, foe, BURST_HARM * e.getValue().size() * power, DamageTypes.WITHER);
			// one of its sicknesses goes on to the foes near it
			Sickness spread = e.getValue().get(knight.getRandom().nextInt(e.getValue().size()));
			for (LivingEntity near : CombatArts.foes(level, knight, foe.getBoundingBox().inflate(SPREAD_RANGE))) {
				if (near == foe || popped.containsKey(near) || near.distanceTo(foe) > SPREAD_RANGE || spread == Sickness.BLIGHT && Restoration.undead(near)) {
					continue;
				}
				Sick theirs = SICK.get(near);
				if (theirs == null || !theirs.by.equals(knight.getUUID())) {
					if (theirs != null) {
						clear(near, theirs);
					}
					theirs = new Sick(knight.getUUID());
					SICK.put(near, theirs);
				}
				give(near, theirs, spread, now);
				Fx.stroke(level, at, near.getBoundingBox().getCenter(), 0.06F, GraveKnight.PLAGUE_GREEN);
			}
		}
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1.2F, 0.5F);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.5F, 0.6F);
		// a forbidden art: corruption, and a crime where a realm's folk see it
		ForbiddenArts.cast(knight, level, false, 0);
		return true;
	}

	// ---- frost: Rime Blow and its shards, Winter's Breath, Grave Cold ---------------------------------------------------------

	private static boolean rimeBlow(ServerLevel level, ServerPlayer knight) {
		LivingEntity foe = foe(knight, REACH);
		if (foe == null) {
			return false;
		}
		if (blow(level, knight, foe, attack(knight) * RIME_BLOW * GraveArms.power(knight)) && foe.isAlive()) {
			freeze(level, foe, FREEZE_TICKS);
		}
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	/** {@code foe} frozen for {@code ticks}: held still (the great foes shrug it off) and rimed. */
	static void freeze(ServerLevel level, LivingEntity foe, int ticks) {
		if (Legendary.boss(foe)) {
			return;
		}
		FROZEN.merge(foe, level.getGameTime() + ticks, Math::max);
		if (!HeldFast.hold(foe, ticks)) {
			// what nothing can hold (the bony) is slowed to a crawl instead
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 5));
		}
		if (foe.canFreeze()) {
			foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), foe.getTicksRequiredToFreeze() + ticks));
		}
		Fx.orb(level, foe.getBoundingBox().getCenter(), foe.getBbWidth() + 0.5F, GraveKnight.FROST_BLUE, ticks);
		level.sendParticles(ParticleTypes.SNOWFLAKE, foe.getX(), foe.getY(0.6), foe.getZ(), 14, 0.3, 0.5, 0.3, 0.02);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	/** Whether {@code foe} is frozen now. */
	static boolean frozen(LivingEntity foe) {
		Long until = FROZEN.get(foe);
		return until != null && until > foe.level().getGameTime();
	}

	/** A blow on the frozen {@code foe}: ice shards fly from it at the foes near it. */
	private static void shards(ServerLevel level, ServerPlayer knight, LivingEntity foe) {
		long now = level.getGameTime();
		if (SHARDED.getOrDefault(foe, 0L) > now) {
			return;
		}
		SHARDED.put(foe, now + SHARD_EVERY);
		Vec3 from = foe.getBoundingBox().getCenter();
		List<LivingEntity> near = new ArrayList<>(CombatArts.foes(level, knight, foe.getBoundingBox().inflate(SHARD_RANGE)));
		near.removeIf(e -> e == foe || e.distanceTo(foe) > SHARD_RANGE);
		near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(foe)));
		float harm = SHARD_HARM * GraveArms.power(knight);
		for (LivingEntity e : near.subList(0, Math.min(SHARD_MOST, near.size()))) {
			Vec3 to = e.getBoundingBox().getCenter();
			Fx.stroke(level, from, to, 0.08F, GraveKnight.FROST_BLUE);
			level.sendParticles(Fx.spark(GraveKnight.FROST_BLUE, 0.7F), to.x, to.y, to.z, 6, 0.2, 0.2, 0.2, 0.05);
			GraveKnight.sideHarm(level, knight, e, harm, DamageTypes.FREEZE);
		}
		level.sendParticles(ParticleTypes.SNOWFLAKE, from.x, from.y, from.z, 16, 0.3, 0.4, 0.3, 0.1);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 0.9F);
	}

	private static boolean breath(ServerLevel level, ServerPlayer knight) {
		Vec3 eye = knight.getEyePosition();
		Vec3 look = knight.getLookAngle();
		float harm = BREATH_HARM * GraveArms.power(knight);
		for (LivingEntity foe : CombatArts.foes(level, knight, knight.getBoundingBox().inflate(BREATH_RANGE + 1.0))) {
			Vec3 to = foe.getBoundingBox().getCenter().subtract(eye);
			double d = to.length();
			if (d > BREATH_RANGE + foe.getBbWidth() / 2.0 || d > 1.0E-3 && to.scale(1.0 / d).dot(look) < BREATH_COS || !knight.hasLineOfSight(foe)) {
				continue;
			}
			GraveKnight.sideHarm(level, knight, foe, harm, DamageTypes.FREEZE);
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, BREATH_SLOW_TICKS, 1), knight);
			if (foe.canFreeze()) {
				foe.setTicksFrozen(Math.min(foe.getTicksRequiredToFreeze() + BREATH_CHILL, foe.getTicksFrozen() + BREATH_CHILL));
			}
		}
		Fx.wave(level, eye.add(0.0, -0.2, 0.0), look, BREATH_RANGE, 3.0F, GraveKnight.FROST_BLUE, 12);
		for (int i = 1; i <= 6; i++) {
			Vec3 at = eye.add(look.scale(BREATH_RANGE * i / 6.0));
			level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 4, 0.15 * i, 0.15 * i, 0.15 * i, 0.02);
		}
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.8F, 0.5F);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.POWDER_SNOW_STEP, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	/** Grave Cold: the first press holds it (no wait yet), the second ends it (the wait starts). */
	private static boolean cold(ServerLevel level, ServerPlayer knight) {
		if (COLDS.containsKey(knight.getUUID())) {
			coldEnd(knight, true);
			return true;
		}
		// (held first: whatever was held before ends now, and its end must not find this cold already begun)
		Concentration.hold(knight, COLD_HELD, COLD_MOST + 20, () -> coldEnd(knight, false));
		COLDS.put(knight.getUUID(), level.getGameTime() + COLD_MOST);
		Fx.ring(level, knight.position().add(0.0, 0.1, 0.0), (float) COLD_RANGE, GraveKnight.FROST_BLUE);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.POWDER_SNOW_PLACE, SoundSource.PLAYERS, 1.0F, 0.5F);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.4F, 1.4F);
		return false;
	}

	/** Grave Cold ends ({@code pressed}: its key again, so the bar starts its own wait; else broken or run out, and the wait is set here). */
	private static void coldEnd(ServerPlayer knight, boolean pressed) {
		if (COLDS.remove(knight.getUUID()) == null) {
			return;
		}
		if (!pressed && engine) {
			Hooks.cooldown(knight, JaymosKingdoms.MOD_ID + ":" + PREFIX + COLD_SKILL, COLD_WAIT);
		}
		if (COLD_HELD.equals(Concentration.holding(knight))) {
			// (Concentration's drop runs the end again: the cold is gone already, so it only puts the working down)
			Concentration.drop(knight);
		}
	}

	/** One bite of {@code knight}'s Grave Cold. */
	private static void coldBite(ServerLevel level, ServerPlayer knight) {
		float harm = COLD_HARM * GraveArms.power(knight);
		for (LivingEntity foe : CombatArts.foes(level, knight, knight.getBoundingBox().inflate(COLD_RANGE))) {
			if (foe.distanceTo(knight) > COLD_RANGE) {
				continue;
			}
			GraveKnight.sideHarm(level, knight, foe, harm, DamageTypes.FREEZE);
			if (foe.isAlive() && knight.getRandom().nextFloat() < COLD_FREEZE) {
				freeze(level, foe, FREEZE_TICKS);
			}
		}
		Fx.ring(level, knight.position().add(0.0, 0.1, 0.0), (float) COLD_RANGE, GraveKnight.FROST_BLUE);
		level.sendParticles(ParticleTypes.SNOWFLAKE, knight.getX(), knight.getY(1.0), knight.getZ(), 24, COLD_RANGE * 0.4, 0.8, COLD_RANGE * 0.4, 0.01);
	}

	// ---- Ghoul's Night ----------------------------------------------------------------------------------------------------------

	private static boolean ghoul(ServerLevel level, ServerPlayer knight) {
		long day = level.getOverworldClockTime();
		Ghoul standing = GHOULS.get(knight.getUUID());
		if (standing != null && standing.standing()) {
			// one at a time, even while it is away with an unloaded chunk; one whose dawn came while it was away crumbles when it loads
			if (Math.floorDiv(day, DAY) < standing.dawnDay) {
				GraveKnight.tell(knight, "message.jaymoskingdoms.grave.one_ghoul");
				return false;
			}
			GHOULS.remove(knight.getUUID());
			LATE.add(standing);
		}
		long now = level.getGameTime();
		Entity body = Necromancy.corpseInSight(knight, level, BODY_REACH);
		EntityType<?> type;
		Vec3 at;
		if (body != null) {
			type = KitchenCompat.sourceType(body);
			at = body.position();
		} else {
			Felled felled = FELLED.get(knight.getUUID());
			if (felled == null || now - felled.when > GHOUL_RECENT || felled.world != level.dimension() || felled.at.distanceTo(knight.position()) > GHOUL_REACH) {
				GraveKnight.tell(knight, "message.jaymoskingdoms.grave.no_fallen");
				return false;
			}
			type = felled.type;
			at = felled.at;
		}
		Climate climate = Climate.at(level, net.minecraft.core.BlockPos.containing(at));
		EntityType<? extends Mob> as = Sorcery.risenAs(type, climate);
		if (body != null) {
			as = RisenBodies.risesAs(level, as, body, climate);
		}
		if (as == null && Necromancy.risesAs(type, climate) == null) {
			GraveKnight.tell(knight, "message.jaymoskingdoms.death.wont_rise");
			return false;
		}
		if (ForbiddenArts.stayed(knight)) {
			return false;
		}
		long life = DAY - Math.floorMod(day, DAY);
		Mob risen = Thralls.raise(level, as != null ? as : Sorcery.zombieOf(climate), at, -1, knight.getUUID(), true, (int) life, null);
		if (risen == null) {
			return false;
		}
		if (body != null) {
			RisenBodies.raised(level, body, risen);
			body.discard();
		} else {
			FELLED.remove(knight.getUUID());
		}
		GHOULS.put(knight.getUUID(), new Ghoul(risen, Math.floorDiv(day, DAY) + 1));
		Fx.beam(level, knight.getEyePosition().add(0.0, -0.3, 0.0), at.add(0.0, 0.4, 0.0), 0.06F, GraveKnight.DEATH, 12);
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), 1.4F, GraveKnight.DEATH, 40);
		level.playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 1.0F, 0.6F);
		Commandments.act(knight, "necromancy");
		ForbiddenArts.cast(knight, level, false, ForbiddenArts.RAISING_CORRUPTION);
		return true;
	}

	private static void died(LivingEntity dead, DamageSource source) {
		if (dead instanceof Player || !(source.getEntity() instanceof ServerPlayer knight) || dead == knight || !GraveKnight.has(knight, GraveKnight.GHOUL)
			|| Thralls.isThrall(dead)) {
			return;
		}
		// never a boss (a ruler, a warlord: whatever shows a boss bar) or one of the cursed (a vampire, a werewolf)
		if (Legendary.boss(dead) || MonsterKinds.is(dead, MonsterKinds.CURSED) || Lycans.cursed(dead) || Vampires.isVampire(dead)) {
			return;
		}
		FELLED.put(knight.getUUID(), new Felled(dead.getType(), dead.position(), dead.level().dimension(), dead.level().getGameTime()));
	}

	// ---- what the perks do to blows -----------------------------------------------------------------------------------------

	/**
	 * (From {@link TreePerks#dealt}) a blow on {@code target}: a foe called by Grave Call hits its caller softer, and bone guards take
	 * their share off a hit on their knight, one breaking (not on a blow the hurt time will turn away).
	 */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (amount <= 0.0F) {
			return amount;
		}
		if (!TAUNTS.isEmpty() && source.getEntity() instanceof Mob mob) {
			Taunt t = TAUNTS.get(mob);
			if (t != null && t.knight.equals(target.getUUID()) && t.until > target.level().getGameTime()) {
				amount *= CALL_HARM;
			}
		}
		if (!BONES.isEmpty() && target instanceof ServerPlayer knight) {
			Bones b = BONES.get(knight.getUUID());
			if (b != null && b.stacks > 0 && b.until > knight.level().getGameTime()) {
				amount *= 1.0F - BONE_GUARD * b.stacks;
				if (target.hurtTime == 0 && source.getEntity() != null && source.getEntity() != knight) {
					b.stacks--;
					knight.level().playSound(null, knight.getX(), knight.getY(), knight.getZ(), SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 0.9F, 1.0F);
					knight.level().sendParticles(Fx.mote(BONE, 0.7F), knight.getX(), knight.getY(1.0), knight.getZ(), 6, 0.4, 0.4, 0.4, 0.06);
				}
			}
		}
		return amount;
	}

	/** After a blow lands: a knight's own swing (or one of the skills' blows) feeds Bloodtide's heal, Sick Steel and the shards. */
	private static void damaged(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (taken <= 0.0F || blocked || GraveKnight.harming() || !(source.getEntity() instanceof ServerPlayer knight) || source.getDirectEntity() != knight
			|| victim == knight || !source.is(DamageTypes.PLAYER_ATTACK) || CombatArts.bleedTick() || CombatArts.striking() && !ours
			|| !GraveArms.blade(knight.getMainHandItem()) || !GraveKnight.sworn(knight)) {
			return;
		}
		ServerLevel level = knight.level();
		if (GraveKnight.has(knight, GraveKnight.BLOODTIDE) && PowersCompat.cuts(victim) > 0) {
			knight.heal(taken * TIDE_HEAL);
			level.sendParticles(Hemomancy.bloodMote(), knight.getX(), knight.getY(0.7), knight.getZ(), 4, 0.25, 0.3, 0.25, 0.02);
		}
		if (!victim.isAlive()) {
			return;
		}
		if (GraveKnight.has(knight, GraveKnight.PESTILENCE)) {
			sicken(level, knight, victim);
		}
		if (GraveKnight.has(knight, GraveKnight.RIME) && frozen(victim)) {
			shards(level, knight, victim);
		}
	}

	// ---- the tick -----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		wards(server);
		bonesTick(server);
		if (!TAUNTS.isEmpty() && server.getTickCount() % 5 == 0) {
			for (Iterator<Map.Entry<Mob, Taunt>> it = TAUNTS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<Mob, Taunt> e = it.next();
				Mob mob = e.getKey();
				ServerPlayer knight = server.getPlayerList().getPlayer(e.getValue().knight);
				if (!mob.isAlive() || knight == null || !knight.isAlive() || knight.level() != mob.level() || e.getValue().until <= mob.level().getGameTime()) {
					it.remove();
				} else if (mob.getTarget() != knight) {
					mob.setTarget(knight);
				}
			}
		}
		sickTick(server);
		if (!FROZEN.isEmpty()) {
			FROZEN.entrySet().removeIf(e -> e.getKey().isRemoved() || e.getValue() <= e.getKey().level().getGameTime());
		}
		if (!SHARDED.isEmpty() && server.getTickCount() % 100 == 0) {
			SHARDED.entrySet().removeIf(e -> e.getKey().isRemoved() || e.getValue() <= e.getKey().level().getGameTime());
		}
		if (!COLDS.isEmpty()) {
			for (Map.Entry<UUID, Long> e : List.copyOf(COLDS.entrySet())) {
				ServerPlayer knight = server.getPlayerList().getPlayer(e.getKey());
				if (knight == null) {
					COLDS.remove(e.getKey());
					continue;
				}
				ServerLevel level = knight.level();
				if (!knight.isAlive() || level.getGameTime() >= e.getValue() || !GraveKnight.has(knight, GraveKnight.COLD)) {
					coldEnd(knight, false);
				} else if ((e.getValue() - level.getGameTime()) % COLD_EVERY == 0) {
					coldBite(level, knight);
				}
			}
		}
		if ((!GHOULS.isEmpty() || !LATE.isEmpty()) && server.getTickCount() % 20 == 0) {
			GHOULS.values().removeIf(GraveSkills::ghoulDone);
			LATE.removeIf(GraveSkills::ghoulDone);
		}
		if (!FELLED.isEmpty() && server.getTickCount() % 200 == 0) {
			long now = server.overworld().getGameTime();
			FELLED.values().removeIf(f -> now - f.when > GHOUL_RECENT * 2L);
		}
	}

	/** Whether {@code g} is done with: gone for good, or at its dawn (and so crumbled now). While its chunk is unloaded it waits. */
	private static boolean ghoulDone(Ghoul g) {
		if (!g.standing()) {
			return true;
		}
		if (g.dawned() && g.mob.level() instanceof ServerLevel level) {
			// dawn: it falls back to dust
			Thralls.crumble(level, g.mob);
			return true;
		}
		return false;
	}

	/** Sanguine Blow's absorption can't hold more than is left of it; at its end what is left goes. */
	private static void wards(MinecraftServer server) {
		if (WARDS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Ward>> it = WARDS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Ward> e = it.next();
			ServerPlayer knight = server.getPlayerList().getPlayer(e.getKey());
			Ward ward = e.getValue();
			if (knight == null) {
				it.remove();
				continue;
			}
			ward.left = Math.min(ward.left, knight.getAbsorptionAmount());
			if (knight.isAlive() && knight.level().getGameTime() < ward.until) {
				continue;
			}
			it.remove();
			knight.setAbsorptionAmount(Math.max(0.0F, knight.getAbsorptionAmount() - Math.max(0.0F, ward.left)));
			Skills.modifier(knight, Attributes.MAX_ABSORPTION, WARD_ID, 0.0, AttributeModifier.Operation.ADD_VALUE);
		}
	}

	/** The bone guards circle their knight as pale motes; spent or run out, they go. */
	private static void bonesTick(MinecraftServer server) {
		if (BONES.isEmpty() || server.getTickCount() % 2 != 0) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Bones>> it = BONES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Bones> e = it.next();
			ServerPlayer knight = server.getPlayerList().getPlayer(e.getKey());
			Bones b = e.getValue();
			if (knight == null || !knight.isAlive() || b.stacks <= 0 || b.until <= knight.level().getGameTime()) {
				it.remove();
				continue;
			}
			ServerLevel level = knight.level();
			double turn = level.getGameTime() * 0.15;
			for (int i = 0; i < b.stacks; i++) {
				double a = turn + i * Math.PI * 2.0 / b.stacks;
				level.sendParticles(Fx.mote(BONE, 0.6F), knight.getX() + Math.cos(a) * 0.9, knight.getY() + 1.1, knight.getZ() + Math.sin(a) * 0.9, 1,
					0.0, 0.0, 0.0, 0.0);
			}
		}
	}

	/** The sicknesses wear off; rot bites. */
	private static void sickTick(MinecraftServer server) {
		if (SICK.isEmpty()) {
			return;
		}
		for (Map.Entry<LivingEntity, Sick> e : List.copyOf(SICK.entrySet())) {
			LivingEntity foe = e.getKey();
			Sick sick = e.getValue();
			if (foe.isRemoved() || !foe.isAlive() || !(foe.level() instanceof ServerLevel level)) {
				SICK.remove(foe);
				continue;
			}
			long now = level.getGameTime();
			Long weak = sick.until.get(Sickness.WEAKNESS);
			if (weak != null && weak <= now) {
				sick.until.remove(Sickness.WEAKNESS);
				AttributeInstance blows = foe.getAttribute(Attributes.ATTACK_DAMAGE);
				if (blows != null) {
					blows.removeModifier(WEAK_ID);
				}
			}
			Long rot = sick.until.get(Sickness.ROT);
			if (rot != null && rot > now && now >= sick.nextRot) {
				sick.nextRot = now + ROT_EVERY;
				ServerPlayer knight = server.getPlayerList().getPlayer(sick.by);
				if (knight != null && knight.level() == level) {
					GraveKnight.sideHarm(level, knight, foe, ROT_HARM * GraveArms.power(knight), DamageTypes.WITHER);
					level.sendParticles(Fx.miasma(GraveKnight.PLAGUE_GREEN, 0.8F), foe.getX(), foe.getY(0.5), foe.getZ(), 4, 0.25, 0.3, 0.25, 0.01);
				}
			}
			sick.until.values().removeIf(until -> until <= now);
			if (sick.until.isEmpty()) {
				SICK.remove(foe);
			}
		}
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void init() {
			net.spell_engine.internals.container.SpellContainerSource.addSource(new net.spell_engine.internals.container.SpellContainerSource.Entry(SOURCE,
				(player, name) -> {
					List<String> spells = spells(player);
					return spells.isEmpty() ? List.of() : List.of(new net.spell_engine.internals.container.SpellContainerSource.SourcedContainer(name, null,
						new net.spell_engine.api.spell.container.SpellContainer(net.spell_engine.api.spell.container.SpellContainer.ContentType.NONE, "", "", "", 0,
							spells, 0)));
				}, GraveSkills::spells), net.spell_engine.internals.container.SpellContainerSource.MAIN_HAND.name());
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(HANDLER, (level, spell, caster, targets, context, position) -> {
				String skill = skillOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return skill != null && caster instanceof ServerPlayer player && cast(player, skill);
			});
		}

		/** Starts {@code spell}'s wait on {@code player}'s bar for {@code ticks}, as a cast would (Grave Cold broken or run out). */
		static void cooldown(ServerPlayer player, String spell, int ticks) {
			try {
				net.spell_engine.api.spell.registry.SpellRegistry.from(player.level()).get(Identifier.parse(spell)).ifPresent(holder ->
					((net.spell_engine.internals.casting.SpellCaster.Player) player).getCooldownManager().set(holder, ticks));
			} catch (RuntimeException | LinkageError e) {
				JaymosKingdoms.LOGGER.debug("Couldn't start Grave Cold's wait on the bar", e);
			}
		}
	}
}
