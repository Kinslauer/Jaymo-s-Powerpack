package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The urge of a Vile soul born in the {@link Wroth} (Andy's picks: "every few days it wants something worse... refuse and it plays
 * you for a minute").
 * <ul>
 * <li><b>It wants.</b> Every few days it wants a thing done, worse the more it has had: something killed, a house set alight,
 * somebody who's done you no harm, somebody who trusts you ({@link Want}). It's heard, never written anywhere.</li>
 * <li><b>Do it</b> within the day, and you're stronger for three.</li>
 * <li><b>Refuse</b>, and it takes you for a minute: your legs aren't yours, and it picks somebody near.</li>
 * </ul>
 * There's no way to be rid of it.
 */
public final class WrothUrge {
	// ---- tuning ----
	private static final long DAY = 24000L;
	/** How long till the first, then how many days between one and the next (least and spread), and how long you have. */
	private static final long FIRST = 2 * DAY, LEAST = 3 * DAY, SPREAD = 2 * DAY, HAVE = DAY;
	/** How long you're stronger, and by how much (blows a share, hearts in health). */
	private static final long STRONG = 3 * DAY;
	private static final double BLOWS = 0.35, HEALTH = 6.0;
	/** How often it says it again (ticks). */
	private static final int SAYS_EVERY = 3600;
	/** How long it has you, how far off it picks somebody, and how near it must be to strike them. */
	static final int HAS_YOU = 1200;
	private static final double PICKS = 40.0, REACH = 3.2;
	private static final int STRIKES_EVERY = 12;
	/** A fire counts lit this near somebody's home (blocks from one of the townsfolk). */
	private static final double NEAR_FOLK = 24.0;
	private static final int LINES = 3;

	/** What it may want, worse and worse. */
	enum Want {
		/** Anything that breathes. */
		BLOOD,
		/** A fire where people live. */
		FIRE,
		/** Somebody of a town or a hold who's done nothing to you. */
		STRANGER,
		/** One who trusts you: a beast of yours, or one of your own crew. */
		TRUSTS;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** How it stands with a player: what it wants (-1 nothing), since when, when it next will, till when they're stronger, and how often it's had its way. */
	record Urge(int want, long since, long next, long strong, int had) {
		static final Codec<Urge> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("want", -1).forGetter(Urge::want),
			Codec.LONG.optionalFieldOf("since", 0L).forGetter(Urge::since),
			Codec.LONG.optionalFieldOf("next", 0L).forGetter(Urge::next),
			Codec.LONG.optionalFieldOf("strong", 0L).forGetter(Urge::strong),
			Codec.INT.optionalFieldOf("had", 0).forGetter(Urge::had)).apply(i, Urge::new));

		@Nullable Want wants() {
			return this.want < 0 || this.want >= Want.values().length ? null : Want.values()[this.want];
		}

		/** It wants {@code what}, from {@code now}. */
		Urge wanting(Want what, long now) {
			return new Urge(what.ordinal(), now, this.next, this.strong, this.had);
		}

		/** It's had what it wanted. */
		Urge fed(long now, long next) {
			return new Urge(-1, now, next, now + STRONG, this.had + 1);
		}

		/** It had to take it for itself. */
		Urge took(long now, long next) {
			return new Urge(-1, now, next, this.strong, this.had);
		}
	}

	/** On a player who has it. */
	public static final AttachmentType<Urge> URGE = AttachmentRegistry.create(JaymosPowers.id("wroth_urge"), b -> b.persistent(Urge.CODEC).copyOnDeath());

	/** Server → client: it has you, and is after the entity {@code target}, for so many ticks yet; 0 lets go. */
	public record Taken(int target, int ticks) implements CustomPacketPayload {
		public static final Type<Taken> TYPE = new Type<>(JaymosPowers.id("wroth_taken"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Taken> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Taken::target,
			ByteBufCodecs.VAR_INT, Taken::ticks, Taken::new);

		@Override
		public Type<Taken> type() {
			return TYPE;
		}
	}

	private record Hold(UUID target, int until) {
	}

	/** Those it has just now. */
	private static final Map<UUID, Hold> TAKEN = new HashMap<>();

	private WrothUrge() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Taken.TYPE, Taken.CODEC);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && player != entity && player.hasAttached(URGE)) {
				killed(player, entity);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer by && level instanceof ServerLevel server && wants(by) == Want.FIRE
				&& (by.getItemInHand(hand).is(Items.FLINT_AND_STEEL) || by.getItemInHand(hand).is(Items.FIRE_CHARGE)) && folk(server, hit.getBlockPos())) {
				fed(by);
			}
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TAKEN.clear());
	}

	/** It's in {@code player} from now on. */
	static void begin(ServerPlayer player) {
		if (!player.hasAttached(URGE)) {
			player.setAttached(URGE, new Urge(-1, time(player), time(player) + FIRST, 0L, 0));
		}
	}

	private static long time(ServerPlayer player) {
		return player.level().getServer().overworld().getGameTime();
	}

	static @Nullable Want wants(ServerPlayer player) {
		Urge urge = player.getAttached(URGE);
		return urge == null ? null : urge.wants();
	}

	/** How many times {@code player} has done what it wanted. */
	static int had(ServerPlayer player) {
		Urge urge = player.getAttached(URGE);
		return urge == null ? 0 : urge.had();
	}

	/** What it wants of one who's given it {@code had} already: nothing worse than that has earned, mostly the worst of it. */
	static Want next(int had, RandomSource random) {
		int worst = Math.min(Want.values().length - 1, had);
		return Want.values()[random.nextInt(3) == 0 ? random.nextInt(worst + 1) : worst];
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Hold hold = TAKEN.get(player.getUUID());
			if (hold != null) {
				has(player, hold, now);
			}
			if ((now + player.getId()) % 20 != 0) {
				continue;
			}
			Urge urge = player.getAttached(URGE);
			if (urge == null) {
				continue;
			}
			long time = time(player);
			strong(player, time < urge.strong());
			if (player.isSpectator() || player.isCreative() || !player.isAlive() || hold != null) {
				continue;
			}
			Want want = urge.wants();
			if (want == null) {
				if (time >= urge.next()) {
					want = next(urge.had(), player.getRandom());
					player.setAttached(URGE, urge.wanting(want, time));
					says(player, want.key());
				}
			} else if (time - urge.since() > HAVE) {
				take(player, now);
			} else if ((time - urge.since()) / 20 % (SAYS_EVERY / 20) == SAYS_EVERY / 20 - 1) {
				says(player, want.key());
			}
		}
	}

	private static void says(ServerPlayer player, String what) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.wroth.urge." + what + "." + player.getRandom().nextInt(LINES))
			.withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F, 0.6F);
	}

	private static void strong(ServerPlayer player, boolean on) {
		set(player.getAttribute(Attributes.ATTACK_DAMAGE), on ? BLOWS : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		set(player.getAttribute(Attributes.MAX_HEALTH), on ? HEALTH : 0.0, AttributeModifier.Operation.ADD_VALUE);
	}

	private static void set(@Nullable AttributeInstance attribute, double amount, AttributeModifier.Operation how) {
		if (attribute == null) {
			return;
		}
		AttributeModifier was = attribute.getModifier(JaymosPowers.id("wroth_strong"));
		if (amount == 0.0) {
			if (was != null) {
				attribute.removeModifier(JaymosPowers.id("wroth_strong"));
			}
		} else if (was == null) {
			attribute.addTransientModifier(new AttributeModifier(JaymosPowers.id("wroth_strong"), amount, how));
		}
	}

	// ---------------------------------------------------------------- what counts

	private static void killed(ServerPlayer player, LivingEntity dead) {
		if (TAKEN.containsKey(player.getUUID())) {
			if (dead.getUUID().equals(TAKEN.get(player.getUUID()).target())) {
				lets(player);
			}
			return;
		}
		Want want = wants(player);
		if (want == null) {
			return;
		}
		boolean counts = switch (want) {
			case BLOOD -> !(dead instanceof Enemy);
			case FIRE -> false;
			case STRANGER -> person(dead) && dead.getLastHurtMob() != player;
			case TRUSTS -> dead instanceof OwnableEntity own && own.getOwner() == player || crewmate(player, dead) || person(dead) && loves(player, dead);
		};
		if (counts) {
			fed(player);
		}
	}

	/** Somebody, not something. */
	static boolean person(LivingEntity e) {
		return e instanceof Player || e instanceof AbstractVillager;
	}

	private static boolean crewmate(ServerPlayer player, LivingEntity dead) {
		String id = WrothHolds.id(dead);
		// (they've been struck off the ladder by now or not, whichever heard of it first: whose they were is on them still)
		return id != null && dead.level() instanceof ServerLevel level && WrothHolds.of(level, player.getStringUUID()) != null
			&& dead.position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(WrothHolds.of(level, player.getStringUUID()).at())) < 96.0;
	}

	/** Whether {@code who} is one of the townsfolk and thinks well of {@code player}. */
	private static boolean loves(ServerPlayer player, LivingEntity who) {
		return KingdomsCompat.call("WrothSoul", "fond", new Class<?>[] {LivingEntity.class, ServerPlayer.class}, false, who, player) instanceof Boolean fond && fond;
	}

	/** Whether people live round {@code at}. */
	private static boolean folk(ServerLevel level, BlockPos at) {
		return !level.getEntitiesOfClass(AbstractVillager.class, new AABB(at).inflate(NEAR_FOLK), LivingEntity::isAlive).isEmpty();
	}

	private static void fed(ServerPlayer player) {
		Urge urge = player.getAttachedOrElse(URGE, new Urge(-1, 0L, 0L, 0L, 0));
		player.setAttached(URGE, urge.fed(time(player), later(player)));
		WrothHunted.held(player, WrothHunted.FED);
		strong(player, true);
		says(player, "fed");
	}

	private static long later(ServerPlayer player) {
		return time(player) + LEAST + (long) (player.getRandom().nextDouble() * SPREAD);
	}

	// ---------------------------------------------------------------- when it has you

	/** It's waited long enough: it takes {@code player}, if there's anybody near to go for. */
	static boolean take(ServerPlayer player, int now) {
		LivingEntity best = null;
		double bestAt = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(PICKS, PICKS * 0.4, PICKS),
			e -> e != player && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
			if (!person(e) && !(e instanceof Mob && !(e instanceof Enemy))) {
				continue;
			}
			// (somebody before something, and the nearest of them)
			double at = e.distanceTo(player) + (person(e) ? 0.0 : PICKS);
			if (at < bestAt) {
				best = e;
				bestAt = at;
			}
		}
		if (best == null || player.isPassenger() || player.isSleeping()) {
			return false;
		}
		TAKEN.put(player.getUUID(), new Hold(best.getUUID(), now + HAS_YOU));
		ServerPlayNetworking.send(player, new Taken(best.getId(), HAS_YOU));
		says(player, "taken");
		return true;
	}

	private static void has(ServerPlayer player, Hold hold, int now) {
		LivingEntity target = player.level() instanceof ServerLevel level && level.getEntity(hold.target()) instanceof LivingEntity e && e.isAlive() ? e : null;
		if (target == null || now > hold.until() || !player.isAlive()) {
			lets(player);
			return;
		}
		if (now % STRIKES_EVERY == 0 && player.distanceTo(target) < REACH + target.getBbWidth() * 0.5 && player.hasLineOfSight(target)) {
			player.attack(target);
			player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
	}

	private static void lets(ServerPlayer player) {
		TAKEN.remove(player.getUUID());
		Urge urge = player.getAttached(URGE);
		if (urge != null) {
			player.setAttached(URGE, urge.took(time(player), later(player)));
		}
		if (ServerPlayNetworking.canSend(player, Taken.TYPE)) {
			ServerPlayNetworking.send(player, new Taken(0, 0));
		}
	}
}
