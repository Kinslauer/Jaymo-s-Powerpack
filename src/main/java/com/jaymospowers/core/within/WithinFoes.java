package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.SeenFighting;
import com.jaymospowers.combat.StanceAbility;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.gifted.GiftKit;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.zfighter.PracticeDummy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * <b>The Within's opponents</b> (Andy, 2026-12-16: "within shadowboxing should spawn an opponent to fight instead of throwing
 * your combo"; his picks the same day). The Shadowbox button in the Within's string editor ({@link WithinEditor#SHADOWBOX})
 * calls one up to fight you, as three small pickers beside it are set for that string ({@link #PICKS}):
 * <ul>
 * <li><b>Who</b>: the grey figure ({@link WithinShadow}, first and the default), or one like any kind you've seen fight
 * ({@link SeenFighting}): a Kingdoms calling as the grey figure dressed and armed as that calling is, a creature as the
 * creature itself. Every one is drawn grey ({@link #FOE}).</li>
 * <li><b>How it fights</b>: your own string ({@link #YOURS}: your four blows in order, in the versions you set, with the
 * weapon's real swings, each showing its line, reds and feints as any fighter's), the weapon's default string
 * ({@link #DEFAULT}), its own way ({@link #OWN}), or only guarding ({@link #GUARDS}). Your string and the default one
 * are offered only for ones that hold weapons, and hold the weapon of the string you were setting (bare hands for a boxing
 * string); its own way, its own.</li>
 * <li><b>How hard</b>: light, steady or hard, as a training partner's spar (Kingdoms' {@code TrainingPartners}): only the
 * share of a blow that's taken ({@link #SHARE}) changes. Every one fights at a real fight's pace, with no rest between its
 * blows (Andy, 2026-12-17: "Within combat should be realtime combat speed").</li>
 * </ul>
 * Up to {@link #MOST} at once, each press one more with its own picks, all fighting together; anyone in the realm can join
 * in (whoever struck it last is who it turns on, for a while). It guards a line, changed after every exchange, and a blow on
 * that line meets a block, a parry, a dodge or the caller's own stance ability, as a dummy's defence ({@link WithinDummies}),
 * and it gives the dummies' read-outs: each blow's number, the bout, how your blows fell against its rhythm and how you met
 * its ({@link StopTiming}). It counts as a spar with a training partner does: your combat mode is on through it
 * ({@link CombatStance#spar}).
 * <p>
 * <b>The bout ends</b> when you fall to a quarter of your health ({@link #FLOOR}): nothing more is taken, its fighters fade,
 * and your health comes back as they do. <b>Beaten</b>, one goes down like a person (any humanoid: {@link Downed}), and
 * you can try your execution picks on it for {@link #DOWN_FADE} ticks; then, or when something would kill it, it breaks
 * into smoke (a creature that can't go down does so at once). Nothing is dropped, no body is left, and nothing bleeds in
 * the Within. It fades too when you leave the Within, open the editor again, or sneak and use it.
 * <p>
 * Kingdoms throws the blows of those it can (its mob combat, by reflection: {@code WithinOpponents}); the rest fight with
 * their own goals, held back only for their opening after each blow ({@link #OPENING_LEAST}).
 */
public final class WithinFoes {
	/** Tag on every opponent (and Kitchen's tag, so no corpse is left). */
	public static final String TAG = "jaymospowers_within_foe";
	static final String NO_CORPSE = "jaymoskitchen.no_corpse";
	/** How it fights. */
	public static final int YOURS = 0, DEFAULT = 1, OWN = 2, GUARDS = 3, MODES = 4;
	/** How hard. */
	public static final int LIGHT = 0, STEADY = 1, HARD = 2, LEVELS = 3;
	/** Most at once, for each caller. */
	public static final int MOST = 3;
	// ---- tuning ----
	/** The share of its blow that's taken, by how hard (a training partner's). */
	static final float[] SHARE = {0.25F, 0.5F, 1.0F};
	/** Nobody is taken under this share of their health: the blow that would ends their bout. */
	static final float FLOOR = 0.25F;
	/** Within this (blocks, between you) it throws; further, it closes in at this speed. */
	static final double REACH = 2.6, CLOSE_SPEED = 1.0;
	/** Its first blow waits this long after it stands up (ticks): long enough to see it stand. */
	static final int FIRST_BLOW = 10;
	/** One who struck it is who it fights for this long (ticks); one further than this from it (blocks) it lets go. */
	static final int STRIKER_HOLD = 200;
	static final double LEASH = 24.0;
	/** Its blows are told back (how you met them) this long after each look (ticks). */
	static final int WATCH = 60;
	/** Down, it waits this long for your execution before it breaks into smoke (ticks). */
	static final int DOWN_FADE = 400;
	/** A spent fighter's health comes back this long after their bout ends (ticks), as its fighters fade. */
	static final int FADE = 20;
	/** Its opening after a blow at least this long (ticks); a blow this long after the opening closed is late. */
	static final int OPENING_LEAST = 10, LATE = 20;
	/** The grey figure fights at this step (a veteran: it feints, and knows the swings you set). */
	static final int GREY_STEP = 2;
	/** A kind's pace: never slower or quicker than this. */
	static final double LEAST_SPEED = 0.2, MOST_SPEED = 0.4;
	/** Where it stands up: this far in front of its caller (blocks), and this far to the side for each already up. */
	static final double AHEAD = 3.0, ASIDE = 1.5;
	/**
	 * (abilities in strings, r2) Your shadow links one of your power's moves off a blow at this chance, by how hard; and
	 * one of your power's moves takes this long (ticks) before its next blow can go.
	 */
	static final float[] LINK_CHANCE = {0.15F, 0.25F, 0.35F};
	static final int AFTER_MOVE = 20;

	/** The grey figure. */
	public static EntityType<WithinShadow> SHADOW;

	/** On an opponent: it's drawn grey. Everyone's client sees it; not saved. */
	public static final AttachmentType<Boolean> FOE = AttachmentRegistry.create(JaymosPowers.id("within_foe"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** The pickers beside the Shadowbox button, for one string: who ("" the grey figure, else a {@link SeenFighting} kind), how it fights, how hard. */
	public record Pick(String who, int how, int hard) {
		public static final Pick FIRST = new Pick("", YOURS, LIGHT);
		public static final Codec<Pick> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("who", "").forGetter(Pick::who),
			Codec.INT.optionalFieldOf("how", YOURS).forGetter(Pick::how),
			Codec.INT.optionalFieldOf("hard", LIGHT).forGetter(Pick::hard)
		).apply(i, Pick::new));
		public static final StreamCodec<ByteBuf, Pick> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Pick::who,
			ByteBufCodecs.VAR_INT, Pick::how, ByteBufCodecs.VAR_INT, Pick::hard, Pick::new);
	}

	/** Each player's pickers, by string kind. Saved; the owner's client sees them (the editor shows them). */
	public static final AttachmentType<Map<String, Pick>> PICKS = AttachmentRegistry.create(JaymosPowers.id("within_foe_picks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Pick.CODEC)).copyOnDeath()
			.syncWith(ByteBufCodecs.<ByteBuf, String, Pick, Map<String, Pick>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, Pick.STREAM_CODEC),
				AttachmentSyncPredicate.targetOnly()));

	/** One opponent up. */
	private static final class Foe {
		final Mob mob;
		final UUID caller;
		final int how, hard;
		/** Whether Kingdoms throws its blows (else its own goals fight). */
		final boolean driven;
		/** The line its guard covers. */
		int line = GuardStances.MID;
		long nextBlow;
		/** Whoever struck it last, and till when it fights them. */
		@Nullable UUID striker;
		long strikerUntil;
		/** Its blow: when it falls (-1 none coming); its opening after (from, until), and when the last closed. */
		long hitAt = -1L, openFrom = -1L, openUntil = -1L, openClosed = Long.MIN_VALUE / 2;
		/** (its own goals) held back from fighting till then. */
		long restUntil;
		/** When it went down (-1: up), and whether it's beaten (it never fights again). */
		long downSince = -1L;
		boolean beaten;
		/** The bout of blows on it: when it began, the last, the total. */
		long boutStart, boutLast;
		float boutTotal;
		/**
		 * (abilities in strings, r2) Your shadow's power: its gifted folk's moves ({@link GiftKit}), what's on each place
		 * of the string it throws (your picks, for an ability set there), the place it's on, each move's cooldown, and
		 * when it may link one off the blow that just fell (-1: none).
		 */
		@Nullable GiftKit kit;
		Gifted.@Nullable Gift gift;
		List<Integer> places = List.of();
		/** The places it throws, in turn ({@link #mixedOrder}: keys at random, the finisher every fourth). */
		List<Integer> order = List.of();
		int at;
		final Map<String, Long> ready = new HashMap<>();
		long linkAt = -1L;

		Foe(Mob mob, UUID caller, int how, int hard, boolean driven) {
			this.mob = mob;
			this.caller = caller;
			this.how = how;
			this.hard = hard;
			this.driven = driven;
		}
	}

	/** A player in a bout: their health as it began, and (spent) when it comes back. */
	private static final class Bout {
		final float health;
		boolean spent;
		long restoreAt;

		Bout(float health) {
			this.health = health;
		}
	}

	/** By the opponent's id. */
	private static final Map<UUID, Foe> FOES = new HashMap<>();
	/** By player. */
	private static final Map<UUID, Bout> BOUTS = new HashMap<>();
	/** A blow taken at a cut is being dealt (the hurt it sets off isn't met again). */
	private static boolean taking;
	private static boolean lateRegistered;

	private WithinFoes() {
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("within_shadow"));
		SHADOW = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<WithinShadow>of(WithinShadow::new, MobCategory.MISC).sized(0.6F, 1.8F).eyeHeight(1.62F).clientTrackingRange(10)
				.noLootTable().noSummon().build(key));
		FabricDefaultAttributeRegistry.register(SHADOW, WithinShadow.createAttributes());
		// nothing bleeds in the Within: you, your friends, its opponents, its dummies (Andy, 2026-12-16)
		BladeBlood.BLOOD.add(0, body -> body.level().dimension() == Within.LEVEL ? BladeBlood.NO_BLOOD : BladeBlood.NO_SAY);
		ServerTickEvents.END_SERVER_TICK.register(WithinFoes::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(WithinFoes::allowDamage);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> afterDamage(entity, source, damageTaken));
		// its blow never strikes you down: at the last you're stopped at the floor (before the Within's own, which would wake you in your body)
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && isFoe(source.getEntity())) {
				player.setHealth(Math.max(1.0F, player.getMaxHealth() * FLOOR));
				spend(player);
				return false;
			}
			return true;
		});
		// what would end one (a creature that can't go down, an execution) breaks it into smoke: registered last of all, so
		// going down (Downed's) comes first
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			if (lateRegistered) {
				return;
			}
			lateRegistered = true;
			ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
				if (!isFoe(entity)) {
					return true;
				}
				smoke((Mob)entity);
				return false;
			});
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// one left over from a bout no longer going (a restart): it goes
			if (entity.entityTags().contains(TAG) && !FOES.containsKey(entity.getUUID())) {
				entity.discard();
			}
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!isFoe(entity) || !player.isShiftKeyDown()) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel) {
				Foe foe = FOES.get(entity.getUUID());
				if (foe != null) {
					fade(foe);
				}
			}
			return InteractionResult.SUCCESS;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			dismiss(handler.player);
			BOUTS.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Foe foe : FOES.values()) {
				foe.mob.discard();
			}
			FOES.clear();
			BOUTS.clear();
		});
	}

	/** Whether {@code entity} is one of the Within's opponents. */
	public static boolean isFoe(@Nullable Entity entity) {
		return entity instanceof Mob && entity.entityTags().contains(TAG);
	}

	// ---- the pickers ----------------------------------------------------------------------------------------------

	/** {@code player}'s pickers for the string kept as {@code kind}. */
	public static Pick pick(Player player, String kind) {
		Pick pick = player.getAttachedOrElse(PICKS, Map.of()).get(kind);
		return pick == null ? Pick.FIRST : pick;
	}

	/** Who can be picked: the grey figure first (""), then each kind {@code player} has seen fight, in order of their keys. */
	public static List<String> roster(ServerPlayer player) {
		List<String> kinds = new ArrayList<>(SeenFighting.seen(player).keySet());
		kinds.sort(null);
		kinds.add(0, "");
		return kinds;
	}

	/** Whether {@code who} holds weapons (so your string and the default one can be thrown by it): the grey figure, a calling, a humanoid creature. */
	public static boolean armed(String who) {
		if (who.isEmpty() || who.startsWith(SeenFighting.KINGDOMS)) {
			return true;
		}
		EntityType<?> type = type(who);
		return type != null && BodyPlan.read(type) == BodyPlan.HUMANOID;
	}

	private static @Nullable EntityType<?> type(String who) {
		Identifier id = Identifier.tryParse(who);
		return id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
	}

	/** (The editor) {@code player} set a picker for the string kept as {@code kind}: {@code what} 0 who (by place on the roster), 1 how, 2 how hard. */
	static void set(ServerPlayer player, String kind, int what, int value) {
		Pick pick = pick(player, kind);
		switch (what) {
			case 0 -> {
				List<String> roster = roster(player);
				String who = value >= 0 && value < roster.size() ? roster.get(value) : "";
				pick = new Pick(who, armed(who) ? pick.how() : OWN, pick.hard());
			}
			case 1 -> pick = new Pick(pick.who(), Mth.clamp(value, armed(pick.who()) ? YOURS : OWN, MODES - 1), pick.hard());
			case 2 -> pick = new Pick(pick.who(), pick.how(), Mth.clamp(value, LIGHT, HARD));
			default -> {
				return;
			}
		}
		Map<String, Pick> all = new HashMap<>(player.getAttachedOrElse(PICKS, Map.of()));
		if (pick.equals(Pick.FIRST)) {
			all.remove(kind);
		} else {
			all.put(kind, pick);
		}
		if (all.isEmpty()) {
			player.removeAttached(PICKS);
		} else {
			player.setAttached(PICKS, Map.copyOf(all));
		}
	}

	// ---- calling one up -------------------------------------------------------------------------------------------

	/** {@code player} pressed Shadowbox on the string kept as {@code kind}: one more opponent stands up, as its pickers are set. */
	static void call(ServerPlayer player, String kind) {
		if (!Within.inside(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		int up = 0;
		for (Foe foe : FOES.values()) {
			if (foe.caller.equals(player.getUUID()) && !foe.beaten) {
				up++;
			}
		}
		if (up >= MOST) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.foe.most").withStyle(ChatFormatting.GRAY));
			return;
		}
		Pick pick = pick(player, kind);
		Map<String, SeenFighting.Fighter> seen = SeenFighting.seen(player);
		String who = pick.who().isEmpty() || seen.containsKey(pick.who()) ? pick.who() : "";
		int how = armed(who) ? Mth.clamp(pick.how(), YOURS, MODES - 1) : Math.max(OWN, pick.how());
		Mob mob = make(level, who);
		if (mob == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.foe.none").withStyle(ChatFormatting.GRAY));
			return;
		}
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 side = new Vec3(-ahead.z, 0.0, ahead.x).scale(ASIDE * (up == 1 ? 1 : up == 2 ? -1 : 0));
		Vec3 at = player.position().add(ahead.scale(AHEAD)).add(side);
		mob.snapTo(at.x, player.getY(), at.z, player.getYRot() + 180.0F, 0.0F);
		mob.setYHeadRot(player.getYRot() + 180.0F);
		mob.addTag(TAG);
		mob.addTag(NO_CORPSE);
		mob.setPersistenceRequired();
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			mob.setDropChance(slot, 0.0F);
		}
		SeenFighting.Fighter fighter = seen.get(who);
		if (who.startsWith(SeenFighting.KINGDOMS)) {
			// one like a calling: the grey figure in that calling's clothes and arms, at its pace and step
			KingdomsCompat.call("WithinOpponents", "dress", new Class<?>[] {Mob.class, String.class}, null, mob,
				who.substring(SeenFighting.KINGDOMS.length()));
			mob.setCustomName(Component.translatable("entity.jaymospowers.within_shadow.like", SeenFighting.name(who)));
		} else if (!who.isEmpty()) {
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), EntitySpawnReason.MOB_SUMMONED, null);
			// (it picks nobody by itself: whom it fights, and when, is set here)
			((com.jaymospowers.mixin.MobGoalsAccessor)mob).jaymospowers$targets().removeAllGoals(goal -> true);
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				mob.setDropChance(slot, 0.0F);
			}
		}
		if (fighter != null) {
			KingdomsCompat.call("WithinOpponents", "skill", new Class<?>[] {Mob.class, int.class}, null, mob, fighter.skill());
			if (mob instanceof WithinShadow) {
				KingdomsCompat.call("WithinOpponents", "pace", new Class<?>[] {Mob.class, double.class, double.class}, null, mob,
					Mth.clamp((double)fighter.speed(), LEAST_SPEED, MOST_SPEED), WithinShadow.DAMAGE);
			}
		} else if (who.isEmpty()) {
			KingdomsCompat.call("WithinOpponents", "skill", new Class<?>[] {Mob.class, int.class}, null, mob, GREY_STEP);
		}
		if (how == YOURS || how == DEFAULT || who.isEmpty()) {
			// the weapon of the string you were setting (bare hands for a boxing string's, or a Z Fighter's or a tail's)
			ItemStack weapon = kind.isEmpty() || kind.startsWith("#") ? ItemStack.EMPTY : WithinRack.sample(player, kind).copyWithCount(1);
			mob.setItemSlot(EquipmentSlot.MAINHAND, weapon);
			mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		// (Andy's w4: it throws by key as you would, mixing sides; the finisher still every fourth blow)
		List<Integer> order = mixedOrder(mob.getRandom());
		if (how == YOURS || how == DEFAULT) {
			script(player, mob, kind, how == YOURS, order);
		}
		mob.setAttached(FOE, true);
		boolean driven = Boolean.TRUE.equals(KingdomsCompat.call("WithinOpponents", "drives", new Class<?>[] {Mob.class}, false, mob));
		Foe foe = new Foe(mob, player.getUUID(), how, Mth.clamp(pick.hard(), LIGHT, HARD), driven);
		if (who.isEmpty()) {
			// (r2) your own shadow has your power: it links its moves off its blows, and throws one where your string has an ability
			com.jaymospowers.api.Power power = com.jaymospowers.core.Powers.of(player);
			foe.kit = power == null ? null : Gifted.kit(power.id());
			if (foe.kit != null) {
				foe.gift = new Gifted.Gift(power.id(), false, Gifted.STEADY, 0, 0, 0);
				if (how == YOURS && !kind.isEmpty()) {
					foe.places = List.copyOf(StringPicks.picks(player, kind));
				}
			}
		}
		foe.order = order;
		foe.nextBlow = level.getGameTime() + FIRST_BLOW;
		foe.line = mob.getRandom().nextInt(3) - 1;
		// (known before it's added: one loaded that isn't known is sent away)
		FOES.put(mob.getUUID(), foe);
		if (!level.addFreshEntity(mob)) {
			FOES.remove(mob.getUUID());
			return;
		}
		join(player);
		CombatStance.spar(player, mob);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY() + 1.0, mob.getZ(), 16, 0.3, 0.6, 0.3, 0.01);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8F, 0.8F);
		Component name = who.isEmpty() ? Component.translatable("entity.jaymospowers.within_shadow") : SeenFighting.name(who);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.foe.called", name,
			Component.translatable("screen.jaymospowers.within.foe.how." + how), Component.translatable("screen.jaymospowers.within.foe.hard." + foe.hard))
			.withStyle(ChatFormatting.AQUA));
	}

	/** The body for {@code who}: the grey figure (for itself or a calling), or the creature; null for none (or a boss). */
	private static @Nullable Mob make(ServerLevel level, String who) {
		if (who.isEmpty() || who.startsWith(SeenFighting.KINGDOMS)) {
			return SHADOW.create(level, EntitySpawnReason.MOB_SUMMONED);
		}
		EntityType<?> type = type(who);
		if (type == null || type.builtInRegistryHolder().is(BodyPlan.BOSSES)) {
			return null;
		}
		Entity made = type.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (made instanceof Mob mob && !(made instanceof WitherBoss) && !(made instanceof EnderDragon)) {
			return mob;
		}
		if (made != null) {
			made.discard();
		}
		return null;
	}

	/**
	 * The string {@code mob} throws, as {@code player} set the one kept as {@code kind} ({@code yours}) or as it is left
	 * ({@code !yours}): a weapon's swings, each in the version set for its place; a boxing style's punches. A Z Fighter's
	 * moves and the tail's have no clip a figure can throw: it fights them plain.
	 */
	private static void script(ServerPlayer player, Mob mob, String kind, boolean yours, List<Integer> order) {
		List<Integer> picks = StringPicks.picks(player, kind);
		Boxing.Style style = boxingStyle(kind);
		if (style != null) {
			List<Integer> punches = new ArrayList<>();
			Boxing.Punch[] all = Boxing.Punch.values();
			for (int place : order) {
				int pick = yours ? picks.get(place) : StringPicks.DEFAULT;
				Boxing.Punch punch = pick >= 0 && pick < all.length && style.pool().contains(all[pick]) ? all[pick] : style.own(place);
				punches.add(punch.ordinal());
			}
			KingdomsCompat.call("WithinOpponents", "box", new Class<?>[] {Mob.class, String.class, List.class}, null, mob, style.id, punches);
			return;
		}
		if (kind.isEmpty() || kind.startsWith("#")) {
			return;
		}
		List<Integer> sides = WithinEditor.sides(player, kind);
		List<String> swings = new ArrayList<>();
		List<Boolean> mirrors = new ArrayList<>();
		for (int place : order) {
			int pick = yours ? picks.get(place) : StringPicks.DEFAULT;
			// (a tail move set in the string: a figure has no tail, so it throws the place's own swing there)
			String swing = pick < 0 && pick != StringPicks.DEFAULT ? null : WithinEditor.animation(player, kind, pick, place);
			if (swing == null) {
				swing = WithinEditor.animation(player, kind, StringPicks.DEFAULT, place);
			}
			if (swing != null) {
				swings.add(swing);
				mirrors.add(yours && sides.get(place) == WithinEditor.LEFT);
			}
		}
		KingdomsCompat.call("WithinOpponents", "script", new Class<?>[] {Mob.class, List.class, List.class}, null, mob, swings, mirrors);
	}

	/** How many strings a called opponent's order runs through before it starts again ({@link #mixedOrder}). */
	static final int MIXED_STRINGS = 8;

	/**
	 * The places a called opponent throws, in turn: string after string of three light blows, each a key at random
	 * (never the same twice running), then the finisher, as a player steering with W, A, D and S would.
	 */
	static List<Integer> mixedOrder(net.minecraft.util.RandomSource random) {
		List<Integer> out = new ArrayList<>(MIXED_STRINGS * (StringPicks.IN_ORDER + 1));
		int last = -1;
		for (int string = 0; string < MIXED_STRINGS; string++) {
			for (int blow = 0; blow < StringPicks.IN_ORDER; blow++) {
				int key = last < 0 ? random.nextInt(StringPicks.KEYS) : random.nextInt(StringPicks.KEYS - 1);
				key = last >= 0 && key >= last ? key + 1 : key;
				out.add(key);
				last = key;
			}
			out.add(StringPicks.FINISHER);
			last = -1;
		}
		return List.copyOf(out);
	}

	private static Boxing.@Nullable Style boxingStyle(String kind) {
		for (Boxing.Style style : Boxing.Style.values()) {
			if (StringPicks.fistKind(style).equals(kind)) {
				return style;
			}
		}
		return null;
	}

	// ---- sending it away ------------------------------------------------------------------------------------------

	/** Every opponent {@code player} called fades (the editor opened again, they left). */
	public static void dismiss(Player player) {
		for (Foe foe : new ArrayList<>(FOES.values())) {
			if (foe.caller.equals(player.getUUID())) {
				fade(foe);
			}
		}
	}

	/** {@code foe} fades away in smoke. */
	private static void fade(Foe foe) {
		FOES.remove(foe.mob.getUUID());
		smoke(foe.mob);
	}

	/** {@code mob} breaks into smoke and is gone: nothing dropped, no body left. */
	private static void smoke(Mob mob) {
		FOES.remove(mob.getUUID());
		if (mob.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 24, 0.3, 0.6, 0.3, 0.02);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 10, 0.3, 0.5, 0.3, 0.01);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.7F, 1.3F);
			for (ServerPlayer player : level.players()) {
				StopTiming.unwatch(player, mob);
			}
		}
		mob.discard();
	}

	// ---- bouts ----------------------------------------------------------------------------------------------------

	/** {@code player} is in a bout (calling one, or striking one, or struck by one). */
	private static Bout join(ServerPlayer player) {
		return BOUTS.computeIfAbsent(player.getUUID(), id -> new Bout(player.getHealth()));
	}

	/** {@code player} fell to the floor: their bout is over. The caller's fighters fade, and their health comes back. */
	private static void spend(ServerPlayer player) {
		Bout bout = join(player);
		if (bout.spent) {
			return;
		}
		bout.spent = true;
		bout.restoreAt = player.level().getGameTime() + FADE;
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.foe.spent").withStyle(ChatFormatting.GOLD));
	}

	/** Their bout's over: their health back as it was (or as it is, if more), combat mode as they had it. */
	private static void restore(ServerPlayer player, Bout bout) {
		if (player.isAlive() && player.getHealth() < bout.health) {
			player.setHealth(Math.min(player.getMaxHealth(), bout.health));
		}
		CombatStance.spar(player, null);
	}

	// ---- blows ----------------------------------------------------------------------------------------------------

	/**
	 * First of the hurt chain ({@code WithinFoesHurtMixin}): an opponent's blow on a player lands at its share, and never takes
	 * them under {@link #FLOOR} of their health (the blow that would ends their bout). Nothing on a spent player lands.
	 */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (FOES.isEmpty() || amount <= 0.0F || !(target instanceof ServerPlayer player)) {
			return amount;
		}
		Foe foe = source.getEntity() == null ? null : FOES.get(source.getEntity().getUUID());
		if (foe == null) {
			return amount;
		}
		Bout bout = join(player);
		if (bout.spent) {
			return 0.0F;
		}
		amount *= SHARE[foe.hard];
		float floor = player.getMaxHealth() * FLOOR;
		if (player.getHealth() - amount > floor) {
			return amount;
		}
		spend(player);
		return Math.max(0.0F, player.getHealth() - floor);
	}

	/** A blow on an opponent: whoever struck it is who it fights; on its guarded line it meets its defence (nothing lands). */
	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (taking || FOES.isEmpty()) {
			return true;
		}
		Foe foe = FOES.get(entity.getUUID());
		if (foe == null || !(entity.level() instanceof ServerLevel level)) {
			// a spent player takes nothing more from them
			if (entity instanceof ServerPlayer player && isFoe(source.getEntity())) {
				Bout bout = BOUTS.get(player.getUUID());
				return bout == null || !bout.spent;
			}
			return true;
		}
		Mob mob = foe.mob;
		// (the game's own pause after a blow, a beaten one lying for its execution: as they are)
		if (mob.hurtTime > 0 || foe.beaten || Downed.isDowned(mob) || amount <= 0.0F) {
			return true;
		}
		long now = level.getGameTime();
		ServerPlayer striker = source.getEntity() instanceof ServerPlayer p && Within.inside(p) ? p : null;
		if (striker != null) {
			Bout bout = join(striker);
			if (!bout.spent) {
				foe.striker = striker.getUUID();
				foe.strikerUntil = now + STRIKER_HOLD;
			}
		}
		boolean winding = foe.hitAt >= 0L && now < foe.hitAt;
		boolean swinging = winding || foe.driven && Boolean.TRUE.equals(KingdomsCompat.call("WithinOpponents", "swinging",
			new Class<?>[] {Mob.class}, false, mob));
		if (swinging || !(source.getEntity() instanceof LivingEntity from) || GuardStances.line(mob, source) != foe.line) {
			return true;
		}
		return !defend(level, foe, source, from, striker, amount, now);
	}

	/** Its defence meets the blow on its guarded line: true if it stopped it (a taken blow lands at a cut, and is false). */
	private static boolean defend(ServerLevel level, Foe foe, DamageSource source, LivingEntity from, @Nullable ServerPlayer striker, float amount, long now) {
		Mob mob = foe.mob;
		ServerPlayer caller = level.getServer().getPlayerList().getPlayer(foe.caller);
		boolean person = BodyPlan.of(mob) == BodyPlan.HUMANOID;
		int roll = person ? mob.getRandom().nextInt(WithinDummies.ABILITY + 1) : WithinDummies.DODGE;
		String word;
		boolean stopped = true;
		if (roll < WithinDummies.ABILITY) {
			switch (roll) {
				case WithinDummies.PARRY -> {
					word = "parried";
					level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.9F, 1.5F);
					WithinDummies.shove(from, mob, WithinDummies.PARRY_SHOVE);
				}
				case WithinDummies.DODGE -> {
					word = "dodged";
					WithinDummies.aside(mob, from);
				}
				default -> {
					word = "blocked";
					level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.8F, 1.0F);
				}
			}
		} else {
			// the stance ability its caller fights with (Seize meets no blow: it turns the blow aside instead)
			StanceAbility.Ability ability = caller == null ? StanceAbility.Ability.TURN_ASIDE : StanceAbility.of(caller);
			if (!ability.defensive()) {
				ability = StanceAbility.Ability.TURN_ASIDE;
			}
			switch (ability) {
				case SIDE_SLIP -> WithinDummies.aside(mob, from);
				case TAKE_IT -> stopped = false;
				case TURN_ASIDE -> WithinDummies.shove(from, mob, StanceAbility.TURN_THROW);
				case SHOULDER_THROUGH -> WithinDummies.shove(from, mob, StanceAbility.SHOULDER_PUSH);
				case WAIT_AND_ANSWER -> foe.nextBlow = Math.min(foe.nextBlow, now + WithinDummies.ANSWER_TICKS);
			}
			word = stopped ? ability.id() : "took_it";
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
		WithinDummies.word(level, mob, word, StopTiming.WORD_COLOR_FAIR);
		Component timing = timing(foe, now);
		if (stopped && striker != null) {
			Component said = Component.translatable("message.jaymospowers.within.dummy.met", Component.translatable(
				"message.jaymospowers.within.timing.line." + StopTiming.lineName(foe.line)));
			striker.sendOverlayMessage((timing == null ? said.copy() : timing.copy().append(" ").append(said)).withStyle(ChatFormatting.WHITE));
		}
		newLine(level, foe);
		if (!stopped) {
			// braced: it takes the blow at a cut (the read-outs follow it)
			taking = true;
			try {
				mob.hurtServer(level, source, amount * StanceAbility.TAKE_CUT);
			} finally {
				taking = false;
			}
		}
		return true;
	}

	/** A blow landed: on an opponent, its number and the bout; from one, its opening begins (one fighting with its own goals). */
	private static void afterDamage(LivingEntity entity, DamageSource source, float taken) {
		if (FOES.isEmpty() || !(entity.level() instanceof ServerLevel level) || taken <= 0.0F) {
			return;
		}
		Foe by = source.getEntity() == null ? null : FOES.get(source.getEntity().getUUID());
		if (by != null && entity instanceof Player && !by.driven) {
			by.restUntil = level.getGameTime() + OPENING_LEAST;
			by.mob.setTarget(null);
		}
		Foe foe = FOES.get(entity.getUUID());
		if (foe == null) {
			return;
		}
		long now = level.getGameTime();
		PracticeDummy.show(level, entity, PracticeDummy.numberText(taken, PracticeDummy.colour(source)));
		if (foe.boutTotal <= 0.0F || now - foe.boutLast > PracticeDummy.BOUT_GAP) {
			foe.boutStart = now;
			foe.boutTotal = 0.0F;
		}
		foe.boutLast = now;
		foe.boutTotal += taken;
		if (source.getEntity() instanceof ServerPlayer striker) {
			float seconds = Math.max(1.0F, (now - foe.boutStart) / 20.0F);
			Component bout = Component.translatable("message.jaymospowers.practice_dummy.bout", PracticeDummy.one(taken), PracticeDummy.one(foe.boutTotal),
				PracticeDummy.one(foe.boutTotal / seconds));
			Component timing = timing(foe, now);
			striker.sendOverlayMessage((timing == null ? bout.copy() : timing.copy().append(" ").append(bout)).withStyle(ChatFormatting.WHITE));
		}
	}

	/** How a blow struck now fell against {@code foe}'s rhythm: before its blow, in its opening after, or late; null otherwise. */
	private static @Nullable Component timing(Foe foe, long now) {
		if (foe.hitAt >= 0L && now < foe.hitAt) {
			return Component.translatable("message.jaymospowers.within.dummy.first", foe.hitAt - now);
		}
		if (foe.openFrom >= 0L && now >= foe.openFrom && now <= foe.openUntil) {
			return Component.translatable("message.jaymospowers.within.dummy.punish", now - foe.openFrom, foe.openUntil - foe.openFrom);
		}
		if (now - foe.openClosed <= LATE && now > foe.openClosed) {
			return Component.translatable("message.jaymospowers.within.dummy.late", now - foe.openClosed);
		}
		return null;
	}

	/** It takes another line to guard, and shows it. */
	private static void newLine(ServerLevel level, Foe foe) {
		int line = foe.line + 1 + foe.mob.getRandom().nextInt(2);
		foe.line = Math.floorMod(line + 1, 3) - 1;
		int guard = foe.line == GuardStances.HIGH ? WithinDummies.HIGH : foe.line == GuardStances.LOW ? WithinDummies.LOW : WithinDummies.MIDDLE;
		PracticeDummy.show(level, foe.mob, WithinDummies.guardName(guard).copy().withStyle(ChatFormatting.AQUA));
	}

	// ---- every tick -----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!FOES.isEmpty()) {
			for (Foe foe : new ArrayList<>(FOES.values())) {
				if (FOES.containsKey(foe.mob.getUUID())) {
					step(server, foe);
				}
			}
		}
		if (BOUTS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Bout>> it = BOUTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Bout> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Bout bout = e.getValue();
			if (player == null) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			if (bout.spent) {
				// the caller's fall ends the bout: their fighters fade
				dismissStanding(player);
				if (now >= bout.restoreAt) {
					restore(player, bout);
					it.remove();
				}
				continue;
			}
			if (KneelOff.held(player)) {
				// (Andy, 2026-12-17: "stop shadowboxing in the within by crouching and kneeling") everyone they called goes
				dismiss(player);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.foe.knelt").withStyle(ChatFormatting.GOLD));
				restore(player, bout);
				it.remove();
				continue;
			}
			if (!fighting(player)) {
				restore(player, bout);
				it.remove();
			}
		}
	}

	/** Whether any opponent still up is {@code player}'s (they called it), or near them in the Within. */
	private static boolean fighting(ServerPlayer player) {
		for (Foe foe : FOES.values()) {
			if (foe.beaten) {
				continue;
			}
			if (foe.caller.equals(player.getUUID()) || player.level() == foe.mob.level() && player.distanceTo(foe.mob) <= LEASH) {
				return true;
			}
		}
		return false;
	}

	/** The opponents {@code player} called that are still standing fade (beaten ones keep waiting for their execution). */
	private static void dismissStanding(ServerPlayer player) {
		for (Foe foe : new ArrayList<>(FOES.values())) {
			if (foe.caller.equals(player.getUUID()) && !foe.beaten) {
				fade(foe);
			}
		}
	}

	private static void step(MinecraftServer server, Foe foe) {
		Mob mob = foe.mob;
		if (mob.isRemoved() || !mob.isAlive()) {
			FOES.remove(mob.getUUID());
			return;
		}
		ServerPlayer caller = server.getPlayerList().getPlayer(foe.caller);
		if (caller == null || !Within.inside(caller) || caller.level() != mob.level() || mob.level().dimension() != Within.LEVEL) {
			fade(foe);
			return;
		}
		ServerLevel level = caller.level();
		long now = level.getGameTime();
		mob.clearFire();
		if (Downed.isDowned(mob)) {
			if (!foe.beaten) {
				foe.beaten = true;
				foe.downSince = now;
				mob.setTarget(null);
				WithinDummies.word(level, mob, "beaten", StopTiming.WORD_COLOR_GOOD);
				caller.sendOverlayMessage(Component.translatable("message.jaymospowers.within.foe.beaten").withStyle(ChatFormatting.GOLD));
			}
			if (now - foe.downSince >= DOWN_FADE) {
				fade(foe);
			}
			return;
		}
		if (foe.beaten) {
			// (up again before its execution: it's over all the same)
			fade(foe);
			return;
		}
		ServerPlayer target = target(server, foe, caller, now);
		if (target == null) {
			mob.setTarget(null);
			mob.getNavigation().stop();
			return;
		}
		if (now % 20L == 0L) {
			StopTiming.watch(target, mob, WATCH);
		}
		if (foe.driven) {
			rhythm(foe, now);
			drive(level, foe, target, now);
		} else {
			own(foe, target, now);
		}
	}

	/** Whom it fights: the one who struck it last, for a while, else its caller; nobody spent, gone, or too far. */
	private static @Nullable ServerPlayer target(MinecraftServer server, Foe foe, ServerPlayer caller, long now) {
		if (foe.striker != null && now < foe.strikerUntil) {
			ServerPlayer striker = server.getPlayerList().getPlayer(foe.striker);
			if (able(striker, foe)) {
				return striker;
			}
		}
		foe.striker = null;
		return able(caller, foe) ? caller : null;
	}

	private static boolean able(@Nullable ServerPlayer player, Foe foe) {
		if (player == null || !player.isAlive() || player.isSpectator() || player.level() != foe.mob.level() || player.distanceTo(foe.mob) > LEASH) {
			return false;
		}
		Bout bout = BOUTS.get(player.getUUID());
		return bout == null || !bout.spent;
	}

	/** Where its swing is (Kingdoms): its blow coming, falling, and its opening after. */
	private static void rhythm(Foe foe, long now) {
		Object got = KingdomsCompat.call("WithinOpponents", "swing", new Class<?>[] {Mob.class}, null, foe.mob);
		long[] swing = got instanceof long[] times && times.length >= 2 ? times : null;
		long hitAt = swing == null ? -1L : swing[0];
		if (hitAt >= 0L && now < hitAt) {
			foe.hitAt = hitAt;
			return;
		}
		if (foe.hitAt >= 0L) {
			// its blow fell (or was spoiled): open until its swing is over
			foe.hitAt = -1L;
			foe.openFrom = now;
			foe.openUntil = Math.max(now + OPENING_LEAST, swing == null ? 0L : swing[1]);
			if (foe.kit != null && foe.how != GUARDS) {
				foe.linkAt = now + 2L;
			}
			if (foe.mob.level() instanceof ServerLevel level) {
				newLine(level, foe);
			}
		}
		if (foe.openFrom >= 0L && now > foe.openUntil) {
			foe.openClosed = foe.openUntil;
			foe.openFrom = -1L;
		}
	}

	/** Kingdoms throws its blows: it closes in, and swings when in reach and its last swing is done (as a training partner's spar). */
	private static void drive(ServerLevel level, Foe foe, ServerPlayer target, long now) {
		Mob mob = foe.mob;
		mob.setTarget(null);
		mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
		boolean swinging = Boolean.TRUE.equals(KingdomsCompat.call("WithinOpponents", "swinging", new Class<?>[] {Mob.class}, false, mob));
		if (mob.distanceTo(target) > REACH) {
			if (!swinging) {
				mob.getNavigation().moveTo(target, CLOSE_SPEED);
			}
			return;
		}
		mob.getNavigation().stop();
		if (foe.how == GUARDS) {
			mob.setAggressive(false);
			return;
		}
		mob.setAggressive(true);
		if (foe.linkAt >= 0L && now >= foe.linkAt) {
			// (r2) now and then it links one of your power's moves off the blow that fell, as you can
			foe.linkAt = -1L;
			if (mob.getRandom().nextFloat() < LINK_CHANCE[foe.hard] && powerMove(level, foe, target, null, now)) {
				foe.openUntil = Math.min(foe.openUntil, now);
				foe.nextBlow = Math.max(foe.nextBlow, now + AFTER_MOVE);
				return;
			}
		}
		if (swinging || now < foe.nextBlow) {
			return;
		}
		int place = foe.order.isEmpty() ? Math.floorMod(foe.at, StringPicks.BLOWS) : foe.order.get(Math.floorMod(foe.at, foe.order.size()));
		int set = place < foe.places.size() ? foe.places.get(place) : StringPicks.DEFAULT;
		if (com.jaymospowers.combat.strings.AbilityPlaces.isAbility(set) && powerMove(level, foe, target, set, now)) {
			// (r2) an ability set at this place: it throws your power's move there, and the string goes on past it
			foe.at++;
			KingdomsCompat.call("WithinOpponents", "skip", new Class<?>[] {Mob.class}, null, mob);
			foe.nextBlow = now + AFTER_MOVE;
			return;
		}
		// (s2: an ability place with nothing ready throws the place's own swing)
		boolean thrown = Boolean.TRUE.equals(KingdomsCompat.call("WithinOpponents", "blow", new Class<?>[] {Mob.class, LivingEntity.class}, false,
			mob, target));
		if (thrown) {
			foe.at++;
			Object got = KingdomsCompat.call("WithinOpponents", "swing", new Class<?>[] {Mob.class}, null, mob);
			long ends = got instanceof long[] times && times.length >= 2 ? times[1] : now + 20L;
			foe.nextBlow = Math.max(ends, now);
		}
	}

	/**
	 * (r2) Your shadow throws one of your power's moves at {@code target}: the one named as the ability {@code pick} is,
	 * if your power's folk have it, else any that's ready and fits how far off you are (none for a pick and no move of
	 * that name). True if one went.
	 */
	private static boolean powerMove(ServerLevel level, Foe foe, ServerPlayer target, @Nullable Integer pick, long now) {
		if (foe.kit == null || foe.gift == null || !(foe.mob instanceof net.minecraft.world.entity.PathfinderMob caster)) {
			return false;
		}
		String wanted = null;
		if (pick != null) {
			com.jaymospowers.combat.strings.AbilityStarts.Entry entry = com.jaymospowers.combat.strings.AbilityStarts.ofPick(pick);
			wanted = entry == null ? null : plain(entry.id);
		}
		double distance = foe.mob.distanceTo(target);
		List<GiftKit.Move> ready = new ArrayList<>();
		for (GiftKit.Move move : foe.kit.moves()) {
			if (move.corruptOnly() || now < foe.ready.getOrDefault(move.name(), 0L) || distance < move.minRange() || distance > move.maxRange()) {
				continue;
			}
			if (wanted != null && (plain(move.name()).contains(wanted) || wanted.contains(plain(move.name())))) {
				ready.add(0, move);
			} else {
				ready.add(move);
			}
		}
		for (GiftKit.Move move : ready) {
			if (move.use().use(level, caster, target, foe.gift)) {
				foe.ready.put(move.name(), now + move.cooldown());
				return true;
			}
		}
		return false;
	}

	private static String plain(String name) {
		return name.toLowerCase(java.util.Locale.ROOT).replace("_", "").replace(" ", "");
	}

	/** Its own goals fight: set on its foe, but held back for its opening after each blow; one that only guards never is. */
	private static void own(Foe foe, ServerPlayer target, long now) {
		Mob mob = foe.mob;
		if (foe.how == GUARDS || now < foe.restUntil || now < foe.nextBlow) {
			mob.setTarget(null);
			mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
			return;
		}
		if (mob.getTarget() != target) {
			mob.setTarget(target);
		}
	}
}
