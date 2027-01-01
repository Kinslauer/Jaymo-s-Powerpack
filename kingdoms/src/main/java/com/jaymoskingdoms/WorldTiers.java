package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.fight.combat.Toughness;
import com.jaymoskingdoms.journal.RungJournal;
import com.jaymoskingdoms.monsters.MonsterGear;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.night.werewolves.WerewolfPlayers;
import com.jaymoskingdoms.player.faith.PatronChampion;
import com.jaymoskingdoms.player.faith.PatronChampions;
import com.jaymoskingdoms.player.skills.Stats;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * (0.7.82) World tiers, our own take on Apotheosis's (its idea only: none of its code, art or text). Each player picks a
 * tier from the ones they've unlocked, from Hearth (the plain game) up to Legend. Monsters and hostile folk (camps'
 * raiders, orcs, goblins, assassins) that come near a player take that player's tier, the highest of anyone who's
 * come near them: more health, armour, toughness, damage and speed. In return the player's luck rises (better chest
 * and fishing loot), their kills give more experience, and both a tiered foe's drops and the chests they open can come
 * with stacks doubled. Tiers unlock by feats: great foes slain (anything with a boss bar, a vanilla boss), a trip to
 * the Nether, the Wither, the Ender Dragon. Everyone near a great foe when it falls shares the kill. A player can go
 * back down at any time, a minute after their last change. (0.7.287, Andy) The monsters of legend (ogres, werewolves,
 * wraiths and the rest) are no longer great foes: one ogre was enough to open Borderlands.
 * <p>
 * (0.7.383, Andy's SevTech picks) Each step up the ladder ends in one deed beside the great foes ({@link Progress#FORGED},
 * {@link Progress#AETHER_TROPHY}, {@link Progress#POD_FLIGHT}, {@link Progress#MAW_SALVAGE}); the Rung Journal
 * ({@code journal/RungJournal}) hints at each and ticks them, {@link GroundChanges} seeds new veins in chunks already loaded
 * when a tier opens, and {@link TierGate} keeps what's beyond a player's tier out of the offers made to them.
 * <p>
 * (0.7.145) The world itself has a tier too, its floor: no one plays below it. It starts at Hearth; the first of the
 * Aether's Giants to fall ({@code remnants/Monoliths}) raises it to Borderlands, lifting everyone (and everyone who joins
 * later) up to it.
 */
public final class WorldTiers {
	/** How near a player a hostile has to come to take their tier (blocks), and how often that's looked for (ticks). */
	/**
	 * (Andy, 2026-11-19: "keep this as a rule global within hearth") In the Hearth tier no single hit on a player (a blow,
	 * a shot, a blast: anything that strikes them) takes more than this share of their full health ({@link #hearthHit}).
	 */
	static final float HEARTH_MOST_HIT = 0.2F;
	static final double TIER_RANGE = 40.0;
	static final int SCAN_TICKS = 20;
	/** A tiered hostile with no player of its tier within {@link #TIER_RANGE} for this long (ticks) falls to the tier of the nearest player. */
	static final long FALL_TICKS = 12000L;
	/** How near a great foe a player has to be when it falls to share the kill (the Ender Dragon: much further). */
	public static final double CREDIT_RANGE = 64.0, DRAGON_CREDIT_RANGE = 160.0;
	/** The wait between a player's tier changes (ticks; never for creative players). */
	static final int CHANGE_COOLDOWN_TICKS = 1200;

	/** Per tier, Hearth to Legend: what a tiered foe gains. Health, damage and speed are shares of its own. */
	public static final double[] HEALTH = {0.0, 0.15, 0.35, 0.60, 1.00};
	public static final double[] DAMAGE = {0.0, 0.10, 0.25, 0.40, 0.60};
	static final double[] ARMOR = {0.0, 2.0, 4.0, 7.0, 10.0};
	static final double[] TOUGHNESS = {0.0, 0.0, 2.0, 4.0, 6.0};
	static final double[] SPEED = {0.0, 0.0, 0.05, 0.08, 0.12};
	/** Per tier: the player's luck, the extra experience from their kills (a share), and the chance each loot stack is doubled. */
	static final double[] LUCK = {0.0, 1.0, 2.0, 3.0, 5.0};
	static final double[] EXPERIENCE = {0.0, 0.15, 0.30, 0.50, 0.75};
	static final double[] DOUBLE_LOOT = {0.0, 0.10, 0.20, 0.35, 0.50};
	/** Per tier, what unlocks it: great foes slain, and the feat it also needs (0: none). */
	static final int[] FOES_NEEDED = {0, 1, 5, 12, 25};
	/**
	 * (0.7.383) Per tier, the feats (bits, all of them) it also needs: Borderlands your first forged iron tool, Wildlands the
	 * Nether and a trophy from the Aether's guardians, Dread the Wither and a pod flown home, Legend the Dragon and a part set
	 * salvaged from a Maw wreck. (0.7.492) And the {@link Knowledge} levels: Borderlands 1, Wildlands 2, Dread 4, Legend 5.
	 */
	static final int[] FEAT_NEEDED = {0, Progress.FORGED | Progress.KNOW_1,
		Progress.NETHER | Progress.AETHER_TROPHY | Progress.KNOW_1 | Progress.KNOW_2,
		Progress.WITHER | Progress.POD_FLIGHT | Progress.KNOW_1 | Progress.KNOW_2 | Progress.KNOW_3 | Progress.KNOW_4,
		Progress.DRAGON | Progress.MAW_SALVAGE | Progress.KNOW_1 | Progress.KNOW_2 | Progress.KNOW_3 | Progress.KNOW_4 | Progress.KNOW_5};
	/** (0.7.383) The tag of items only the Aether's guardians give (their trophies). */
	static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> TROPHIES = net.minecraft.tags.TagKey.create(
		net.minecraft.core.registries.Registries.ITEM, JaymosKingdoms.id("aether_trophies"));
	/** (0.7.383) Materials (Jaymo's Tinkering ids) that make a forged part count as iron work for the first deed. */
	static final java.util.Set<String> IRONWORK = java.util.Set.of("iron", "pig_iron", "steel");

	public enum Tier {
		HEARTH(Items.CAMPFIRE, 0xFF8FB86A),
		BORDERLANDS(Items.IRON_SWORD, 0xFFE0C04A),
		WILDLANDS(Items.CRYING_OBSIDIAN, 0xFFE08A3A),
		DREAD(Items.WITHER_SKELETON_SKULL, 0xFFD04848),
		LEGEND(Items.DRAGON_HEAD, 0xFFB070E8);

		public final net.minecraft.world.item.Item icon;
		public final int color;

		Tier(net.minecraft.world.item.Item icon, int color) {
			this.icon = icon;
			this.color = color;
		}

		public String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		public Component title() {
			return Component.translatable("tier.jaymoskingdoms." + key());
		}

		public static Tier byOrdinal(int i) {
			Tier[] all = values();
			return all[Math.clamp(i, 0, all.length - 1)];
		}

		/** What this tier does, a line each: foes, then rewards. */
		public List<Component> effects() {
			List<Component> out = new ArrayList<>();
			int i = ordinal();
			if (i == 0) {
				out.add(Component.translatable("tier.jaymoskingdoms.effect.none"));
				return out;
			}
			out.add(Component.translatable("tier.jaymoskingdoms.effect.health", pct(HEALTH[i])));
			out.add(Component.translatable("tier.jaymoskingdoms.effect.damage", pct(DAMAGE[i])));
			out.add(Component.translatable("tier.jaymoskingdoms.effect.armor", num(ARMOR[i]), num(TOUGHNESS[i])));
			if (SPEED[i] > 0.0) {
				out.add(Component.translatable("tier.jaymoskingdoms.effect.speed", pct(SPEED[i])));
			}
			out.add(Component.translatable("tier.jaymoskingdoms.effect.luck", num(LUCK[i])));
			out.add(Component.translatable("tier.jaymoskingdoms.effect.experience", pct(EXPERIENCE[i])));
			out.add(Component.translatable("tier.jaymoskingdoms.effect.loot", pct(DOUBLE_LOOT[i])));
			return out;
		}

		/** What unlocks it. */
		public Component requirement() {
			int i = ordinal();
			if (i == 0) {
				return Component.translatable("tier.jaymoskingdoms.need.none");
			}
			Component text = Component.translatable(FOES_NEEDED[i] == 1 ? "tier.jaymoskingdoms.need.foe" : "tier.jaymoskingdoms.need.foes", FOES_NEEDED[i]);
			// (0.7.492) of the knowledge bits, only the highest is named (it wants the ones below)
			int knowledge = FEAT_NEEDED[i] & Knowledge.ALL;
			int top = Integer.highestOneBit(knowledge);
			for (int bit : Progress.BITS) {
				if ((FEAT_NEEDED[i] & bit) != 0 && ((bit & Knowledge.ALL) == 0 || bit == top)) {
					text = Component.translatable("tier.jaymoskingdoms.need.and", text, Component.translatable("tier.jaymoskingdoms.feat." + Progress.featKey(bit)));
				}
			}
			return text;
		}

		private static String pct(double share) {
			return Math.round(share * 100.0) + "%";
		}

		private static String num(double v) {
			return v == Math.rint(v) ? Integer.toString((int)v) : Double.toString(v);
		}
	}

	/** A player's way up: great foes slain, feats done (bits), and the highest tier opened (by feats or an op). */
	public record Progress(int foes, int feats, int unlocked) {
		public static final int NETHER = 1, WITHER = 2, DRAGON = 4;
		/** (0.7.383) The ladder's exit deeds: a first forged iron tool, a trophy home from the Aether, a pod flown and landed home, a Maw wreck salvaged. */
		public static final int FORGED = 8, AETHER_TROPHY = 16, POD_FLIGHT = 32, MAW_SALVAGE = 64;
		/** (0.7.492) The {@link Knowledge} bosses slain: the Goblin King, the Ogre King, the Skeleton Lord, the Piglin King, the Wither. */
		public static final int KNOW_1 = 128, KNOW_2 = 256, KNOW_3 = 512, KNOW_4 = 1024, KNOW_5 = 2048;
		/** Every feat bit, in the order they're listed. */
		static final int[] BITS = {KNOW_1, KNOW_2, KNOW_3, KNOW_4, KNOW_5, NETHER, WITHER, DRAGON, FORGED, AETHER_TROPHY, POD_FLIGHT, MAW_SALVAGE};
		public static final Progress NONE = new Progress(0, 0, 0);
		static final Codec<Progress> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("foes", 0).forGetter(Progress::foes),
			Codec.INT.optionalFieldOf("feats", 0).forGetter(Progress::feats),
			Codec.INT.optionalFieldOf("unlocked", 0).forGetter(Progress::unlocked)
		).apply(i, Progress::new));
		static final StreamCodec<RegistryFriendlyByteBuf, Progress> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Progress::foes, ByteBufCodecs.VAR_INT, Progress::feats, ByteBufCodecs.VAR_INT, Progress::unlocked, Progress::new);

		public boolean has(int feat) {
			return (this.feats & feat) != 0;
		}

		/** (0.7.388) The further of two: every foe and feat either has, and the higher opened tier. */
		public Progress merge(Progress other) {
			return new Progress(Math.max(this.foes, other.foes), this.feats | other.feats, Math.max(this.unlocked, other.unlocked));
		}

		/** Whether its feats alone open tier {@code i}. */
		public boolean earned(int i) {
			return this.foes >= FOES_NEEDED[i] && (this.feats & FEAT_NEEDED[i]) == FEAT_NEEDED[i];
		}

		/** The highest tier open to it: earned in order, or opened by an op. */
		public int open() {
			return openIgnoring(0);
		}

		/** (0.7.492) As {@link #open}, as if the tiers didn't want the feats in {@code ignored} (what it was before knowledge). */
		public int openIgnoring(int ignored) {
			int top = 0;
			while (top + 1 < FOES_NEEDED.length && this.foes >= FOES_NEEDED[top + 1]
				&& (this.feats & FEAT_NEEDED[top + 1] & ~ignored) == (FEAT_NEEDED[top + 1] & ~ignored)) {
				top++;
			}
			return Math.max(top, this.unlocked);
		}

		static String featKey(int feat) {
			return switch (feat) {
				case NETHER -> "nether";
				case WITHER -> "wither";
				case DRAGON -> "dragon";
				case FORGED -> "forged";
				case AETHER_TROPHY -> "aether_trophy";
				case POD_FLIGHT -> "pod_flight";
				case KNOW_1 -> "goblin_king";
				case KNOW_2 -> "ogre_king";
				case KNOW_3 -> "skeleton_lord";
				case KNOW_4 -> "piglin_king";
				case KNOW_5 -> "knowledge_wither";
				default -> "maw_salvage";
			};
		}

		/** The bit of a feat's key (see {@link #featKey}), or 0. */
		public static int bitOf(String key) {
			for (int bit : BITS) {
				if (featKey(bit).equals(key)) {
					return bit;
				}
			}
			return 0;
		}
	}

	/** Each player's chosen tier (its ordinal). Saved, kept through death, synced to its own player (the screen). */
	public static final AttachmentType<Integer> TIER = AttachmentRegistry.create(JaymosKingdoms.id("world_tier"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/** Each player's {@link Progress}. Saved, kept through death, synced to its own player. */
	public static final AttachmentType<Progress> PROGRESS = AttachmentRegistry.create(JaymosKingdoms.id("world_tier_progress"),
		builder -> builder.persistent(Progress.CODEC).copyOnDeath().syncWith(Progress.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));
	/** When a player last changed tier (game time). Not saved. */
	static final AttachmentType<Long> CHANGED = AttachmentRegistry.create(JaymosKingdoms.id("world_tier_changed"));
	/** (0.7.145) The world's floor tier (its ordinal), on the Overworld: no player's tier is below it. */
	static final AttachmentType<Integer> FLOOR = AttachmentRegistry.create(JaymosKingdoms.id("world_tier_floor"), builder -> builder.persistent(Codec.INT));
	/** The tier a hostile has taken (its ordinal). Saved with it. */
	public static final AttachmentType<Integer> MOB_TIER = AttachmentRegistry.create(JaymosKingdoms.id("mob_world_tier"), builder -> builder.persistent(Codec.INT));
	/** The last game time a player of at least a hostile's tier was near it (old saves: none, so it starts counting when next seen). Saved with it. */
	static final AttachmentType<Long> MOB_TIER_SEEN = AttachmentRegistry.create(JaymosKingdoms.id("mob_world_tier_seen"), builder -> builder.persistent(Codec.LONG));

	private static final Identifier HEALTH_ID = JaymosKingdoms.id("world_tier_health"), DAMAGE_ID = JaymosKingdoms.id("world_tier_damage"),
		ARMOR_ID = JaymosKingdoms.id("world_tier_armor"), TOUGHNESS_ID = JaymosKingdoms.id("world_tier_toughness"),
		SPEED_ID = JaymosKingdoms.id("world_tier_speed"), LUCK_ID = JaymosKingdoms.id("world_tier_luck");

	/** Player → server: enter tier {@code tier} (its ordinal). */
	public record Choose(int tier) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(JaymosKingdoms.id("world_tier_choose"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.tier), buf -> new Choose(buf.readVarInt()));

		@Override
		public Type<Choose> type() {
			return TYPE;
		}
	}

	private WorldTiers() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Choose.TYPE, (payload, context) -> choose(context.player(), payload.tier()));
		ServerTickEvents.END_SERVER_TICK.register(WorldTiers::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			// (/maxworld: lifted while it's on, put back if it was turned off while they were away; before the floor lifts them)
			MaxWorld.joined(handler.player);
			keepOpened(handler.player);
			lift(handler.player);
			luck(handler.player);
			catchUp(handler.player);
		});
		// (0.7.383) the first deed: an iron part hammered at a Smithing Anvil, or an iron tool built at a Tinker Station
		PowersCompat.onForged((smith, result) -> {
			if (ironwork(result)) {
				feat(smith, Progress.FORGED);
			}
		});
		PowersCompat.onToolBuilt((smith, tool) -> feat(smith, Progress.FORGED));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> luck(newPlayer));
		ServerLivingEntityEvents.AFTER_DEATH.register(WorldTiers::died);
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			Entity entity = context.getOptional(LootContextParams.THIS_ENTITY);
			int tier;
			if (entity instanceof ServerPlayer player) {
				// a chest's loot, for the player opening it
				boolean chest = table.unwrapKey().filter(k -> k.identifier().getPath().startsWith("chests/")).isPresent();
				tier = chest ? of(player).ordinal() : 0;
			} else {
				tier = entity == null ? 0 : entity.getAttachedOrElse(MOB_TIER, 0);
				// (BWM batch 5) slain in an emerald beacon's watch: a step higher
				tier = entity == null ? 0 : Math.min(DOUBLE_LOOT.length - 1, tier + BeaconWatch.lootStep(entity));
			}
			if (tier <= 0) {
				return;
			}
			List<ItemStack> extra = new ArrayList<>();
			for (ItemStack stack : drops) {
				if (!stack.isEmpty() && context.getRandom().nextDouble() < DOUBLE_LOOT[tier]) {
					extra.add(stack.copy());
				}
			}
			drops.addAll(extra);
		});
	}

	/**
	 * A hit on {@code player} as it lands ({@code HearthHitMixin}, before armour): in Hearth no more than
	 * {@link #HEARTH_MOST_HIT} of their full health. Falls, fire, drowning, hunger and the like aren't hits; nor is anything
	 * that ignores invulnerability (the void, /kill), and the downed are past it (a finishing blow is a finishing blow).
	 * Nor is Jaymo's Powers' finishing step ({@link Toughness#WOUNDS}): when a blow blacks out the head or the torso, Wounds
	 * ends the body through it, carrying the striker as its source. Capped, it cost 4 health instead of downing (Andy,
	 * 2026-11-25: "fix"); the blow that blacked them out was capped already.
	 */
	public static float hearthHit(Player player, net.minecraft.world.damagesource.DamageSource source, float amount) {
		if (amount <= 0.0F || of(player) != Tier.HEARTH || source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
			|| source.is(Toughness.WOUNDS) || Downed.isDowned(player) || source.getEntity() == null && source.getDirectEntity() == null
			&& !source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) {
			return amount;
		}
		return Math.min(amount, player.getMaxHealth() * HEARTH_MOST_HIT);
	}

	public static Tier of(Player player) {
		return Tier.byOrdinal(player.getAttachedOrElse(TIER, 0));
	}

	public static Progress progress(Player player) {
		return player.getAttachedOrElse(PROGRESS, Progress.NONE);
	}

	/** (0.7.383) The great foes tier {@code tier} wants slain. */
	public static int foesNeeded(int tier) {
		return FOES_NEEDED[Math.clamp(tier, 0, FOES_NEEDED.length - 1)];
	}

	/** (0.7.383) The feats (bits) tier {@code tier} also wants. */
	public static int featNeeded(int tier) {
		return FEAT_NEEDED[Math.clamp(tier, 0, FEAT_NEEDED.length - 1)];
	}

	/**
	 * (0.7.383) Marks a deed done for {@code player} by its key ({@code "forged"}, {@code "aether_trophy"}, {@code "pod_flight"},
	 * {@code "maw_salvage"}): Jaymo's Powers tells of the last two through here. Nothing for a key that isn't a feat.
	 */
	public static void deed(ServerPlayer player, String key) {
		int bit = Progress.bitOf(key);
		if (bit != 0) {
			feat(player, bit);
		}
	}

	/** Whether a hammered part is iron work: its material (the first custom model string) is iron, pig iron or steel. */
	private static boolean ironwork(ItemStack part) {
		var data = part.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		return data != null && !data.strings().isEmpty() && IRONWORK.contains(data.strings().get(0));
	}

	/** Whether {@code player} carries something only the Aether's guardians give. */
	public static boolean carriesTrophy(Player player) {
		return player.getInventory().contains(stack -> !stack.isEmpty() && stack.is(TROPHIES));
	}

	/** (0.7.383) A player already in a tier keeps it when the ladder gains rungs: what they stand in counts as opened. */
	private static void keepOpened(ServerPlayer player) {
		Progress p = progress(player);
		int chosen = of(player).ordinal();
		if (p.unlocked() < chosen) {
			player.setAttached(PROGRESS, new Progress(p.foes(), p.feats(), chosen));
		}
	}

	/**
	 * Whether {@code player} has the world tiers at all: a tier past Hearth is open to them, they stand in one, or they're in
	 * creative. Until then their screens don't show the tiers.
	 */
	public static boolean unlocked(Player player) {
		return player.isCreative() || of(player).ordinal() > 0 || progress(player).open() > 0;
	}

	/** Whether {@code player} may enter {@code tier}: it's open to them, or they're in creative. */
	public static boolean open(Player player, Tier tier) {
		return player.isCreative() || tier.ordinal() <= progress(player).open();
	}

	/** Game ticks until {@code player} may change tier again (0: now). */
	public static long waitLeft(Player player) {
		if (player.isCreative()) {
			return 0L;
		}
		Long at = player.getAttached(CHANGED);
		return at == null ? 0L : Math.max(0L, at + CHANGE_COOLDOWN_TICKS - player.level().getGameTime());
	}

	private static void choose(ServerPlayer player, int ordinal) {
		if (ordinal < 0 || ordinal >= Tier.values().length) {
			return;
		}
		Tier tier = Tier.values()[ordinal];
		if (tier == of(player) || !open(player, tier)) {
			return;
		}
		Tier floor = Tier.byOrdinal(floor(player.level().getServer()));
		if (tier.ordinal() < floor.ordinal()) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.tier.below_floor", floor.title().copy().withColor(floor.color))
				.withStyle(ChatFormatting.GRAY));
			return;
		}
		long left = waitLeft(player);
		if (left > 0L) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.tier.wait", (left + 19) / 20).withStyle(ChatFormatting.GRAY));
			return;
		}
		set(player, tier);
	}

	/** Puts {@code player} in {@code tier}: their luck, and the word of it. */
	static void set(ServerPlayer player, Tier tier) {
		Tier was = of(player);
		player.setAttached(TIER, tier.ordinal());
		player.setAttached(CHANGED, player.level().getGameTime());
		luck(player);
		boolean up = tier.ordinal() > was.ordinal();
		if (up && tier.ordinal() >= RungJournal.GIVEN_AT) {
			RungJournal.give(player);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), up ? SoundEvents.RESPAWN_ANCHOR_CHARGE : SoundEvents.BEACON_DEACTIVATE,
			SoundSource.PLAYERS, 0.8F, up ? 0.8F + 0.1F * tier.ordinal() : 1.0F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.tier.entered", tier.title().copy().withColor(tier.color))
			.withStyle(ChatFormatting.GOLD));
	}

	// ---- the world's floor (0.7.145) -------------------------------------------------------------------------------------

	/** The world's floor tier (its ordinal): Hearth until the first of the Aether's Giants falls. */
	public static int floor(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(FLOOR, 0);
	}

	/** Raises the world's floor to {@code tier} (never lowers it) and lifts every player up to it. */
	public static void raiseFloor(MinecraftServer server, int tier) {
		if (tier <= floor(server)) {
			return;
		}
		setFloor(server, tier);
	}

	/** Sets the world's floor to {@code tier} and lifts every player up to it. */
	static void setFloor(MinecraftServer server, int tier) {
		Factions.level(server).setAttached(FLOOR, Math.clamp(tier, 0, Tier.values().length - 1));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			lift(player);
		}
	}

	/** Lifts {@code player} to the world's floor: the tier opened to them, and entered if they're below it. */
	static void lift(ServerPlayer player) {
		int floor = floor(player.level().getServer());
		if (floor <= 0) {
			return;
		}
		Progress p = progress(player);
		if (p.unlocked() < floor) {
			update(player, new Progress(p.foes(), p.feats(), floor));
		}
		if (of(player).ordinal() < floor) {
			set(player, Tier.byOrdinal(floor));
		}
	}

	/** The player's luck for their tier (a modifier that isn't saved, so it's put back on joining and respawning). */
	private static void luck(ServerPlayer player) {
		AttributeInstance luck = player.getAttribute(Attributes.LUCK);
		if (luck == null) {
			return;
		}
		double amount = LUCK[of(player).ordinal()];
		if (amount <= 0.0) {
			luck.removeModifier(LUCK_ID);
		} else {
			luck.addOrUpdateTransientModifier(new AttributeModifier(LUCK_ID, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	// ---- hostiles take a tier ------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN_TICKS != 0) {
			return;
		}
		long now = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			if (Stacked.in(player, Level.NETHER)) {
				feat(player, Progress.NETHER);
			}
			// (0.7.383) back in the Overworld with a trophy from the Aether's guardians
			if (Stacked.in(player, Level.OVERWORLD) && !progress(player).has(Progress.AETHER_TROPHY) && carriesTrophy(player)) {
				feat(player, Progress.AETHER_TROPHY);
			}
			int tier = of(player).ordinal();
			for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(TIER_RANGE),
				m -> m.isAlive() && hostile(m))) {
				// (2026-11-19, Andy) a hostile of the harsh lands takes the player's tier its land's steps higher (HarshLands)
				int want = HarshLands.tierFor(mob, tier);
				int has = mob.getAttachedOrElse(MOB_TIER, 0);
				if (has < want) {
					raise(mob, want);
					has = want;
				}
				if (has > 0 && has <= want) {
					mob.setAttached(MOB_TIER_SEEN, now);
				}
			}
		}
		// (a hostile no player of its tier has been near for a while takes the tier of the nearest player instead, its land's
		// steps above it)
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			int tier = of(player).ordinal();
			for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(TIER_RANGE),
				m -> m.isAlive() && m.getAttachedOrElse(MOB_TIER, 0) > HarshLands.tierFor(m, tier) && hostile(m) && !m.hasAttached(RustStorms.RAGED))) {
				Long seen = mob.getAttached(MOB_TIER_SEEN);
				if (seen == null) {
					mob.setAttached(MOB_TIER_SEEN, now);
				} else if (now - seen >= FALL_TICKS && mob.level().getNearestPlayer(mob, TIER_RANGE) == player) {
					raise(mob, HarshLands.tierFor(mob, tier));
					mob.setAttached(MOB_TIER_SEEN, now);
				}
			}
		}
	}

	/** Monsters (not a player's own) and the folk who are always foes: camps' raiders, orcs, goblins, assassins. */
	public static boolean hostile(Mob mob) {
		// (0.7.518) champions scale themselves, and their adds are not tiered
		if (mob instanceof PatronChampion || PatronChampions.isAdd(mob)) {
			return false;
		}
		if (mob instanceof Folk folk) {
			return folk.style() == FactionType.BARBARIAN || Orcs.isOrc(folk) || Goblins.isGoblin(folk) || Assassins.is(folk);
		}
		if (mob instanceof com.jaymoskingdoms.wild.WildBeast || mob instanceof com.jaymoskingdoms.dragons.WindDragon) {
			// a wild beast or a wind dragon is a foe only while it hunts a player
			return mob.getTarget() instanceof Player;
		}
		if (Orcs.isOrc(mob) || Goblins.isGoblin(mob)) {
			// (0.7.292) a goblin or an orc as an MCA villager
			return true;
		}
		if (Highwaymen.is(mob)) {
			// (Mohknee's road bandits)
			return true;
		}
		if (!(mob instanceof Enemy) || Thralls.isThrall(mob)) {
			return false;
		}
		if (mob instanceof com.jaymoskingdoms.monsters.Werewolf w && WerewolfPlayers.puppet(w)) {
			return false;
		}
		return !(mob instanceof OwnableEntity owned) || owned.getOwnerReference() == null;
	}

	/** Gives {@code mob} tier {@code tier}'s strength, keeping how hurt it is. */
	static void raise(Mob mob, int tier) {
		boolean first = mob.getAttachedOrElse(MOB_TIER, 0) == 0;
		float share = mob.getMaxHealth() > 0.0F ? mob.getHealth() / mob.getMaxHealth() : 1.0F;
		modify(mob, Attributes.MAX_HEALTH, HEALTH_ID, HEALTH[tier], AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		modify(mob, Attributes.ATTACK_DAMAGE, DAMAGE_ID, DAMAGE[tier], AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		modify(mob, Attributes.ARMOR, ARMOR_ID, ARMOR[tier], AttributeModifier.Operation.ADD_VALUE);
		modify(mob, Attributes.ARMOR_TOUGHNESS, TOUGHNESS_ID, TOUGHNESS[tier], AttributeModifier.Operation.ADD_VALUE);
		modify(mob, Attributes.MOVEMENT_SPEED, SPEED_ID, SPEED[tier], AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		mob.setHealth(mob.getMaxHealth() * share);
		mob.setAttached(MOB_TIER, tier);
		// (0.7.105) and the tier shows: gear for it (MonsterGear), the first time it takes one
		if (first && mob.level() instanceof net.minecraft.server.level.ServerLevel level) {
			MonsterGear.arm(level, mob, tier);
		}
	}

	private static void modify(Mob mob, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation op) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (amount == 0.0) {
			instance.removeModifier(id);
		} else {
			instance.addOrReplacePermanentModifier(new AttributeModifier(id, amount, op));
		}
	}

	// ---- kills: experience, and feats ----------------------------------------------------------------------------------

	private static void died(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		// a tiered foe's extra experience, for the player who killed it
		Player killer = entity.getLastHurtByPlayer();
		int tier = entity.getAttachedOrElse(MOB_TIER, 0);
		if (tier > 0 && killer instanceof ServerPlayer && entity.shouldDropExperience()) {
			int extra = (int)Math.round(entity.getExperienceReward(level, killer) * EXPERIENCE[tier]);
			if (extra > 0) {
				ExperienceOrb.award(level, entity.position(), extra);
			}
		}
		EntityType<?> type = entity.getType();
		boolean dragon = type == EntityTypes.ENDER_DRAGON, wither = type == EntityTypes.WITHER;
		// (0.7.492) and the knowledge bosses: they earn their level besides
		int knowledge = Knowledge.bitFor(entity);
		if (!(dragon || wither || type == EntityTypes.ELDER_GUARDIAN || type == EntityTypes.WARDEN || BossBars.boss(entity) || knowledge != 0)) {
			return;
		}
		// a great foe: everyone near shares the kill
		double range = dragon ? DRAGON_CREDIT_RANGE : CREDIT_RANGE;
		// (0.7.388) worked out before any is saved: update() spreads to the party, which must not be counted twice
		java.util.Map<ServerPlayer, Progress> credit = new java.util.LinkedHashMap<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || (player != killer && player.distanceToSqr(entity) > range * range)) {
				continue;
			}
			Progress p = progress(player);
			int feats = p.feats() | (dragon ? Progress.DRAGON : 0) | (wither ? Progress.WITHER : 0) | knowledge;
			credit.put(player, new Progress(p.foes() + 1, feats, p.unlocked()));
		}
		credit.forEach(WorldTiers::update);
	}

	/** (0.7.492) Adds the feat bits {@code bits} to {@code player}'s progress (and their party's), quietly but for what it opens. */
	public static void grant(ServerPlayer player, int bits) {
		Progress p = progress(player);
		update(player, new Progress(p.foes(), p.feats() | bits, p.unlocked()));
	}

	private static void feat(ServerPlayer player, int feat) {
		Progress p = progress(player);
		if (!p.has(feat)) {
			update(player, new Progress(p.foes(), p.feats() | feat, p.unlocked()));
			if (feat >= Progress.FORGED && (feat & Knowledge.ALL) == 0) {
				// (0.7.383) a deed of the ladder: a murmur (hints, never a statement); (0.7.494) no longer a line in the Tidings
				String key = Progress.featKey(feat);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.deed." + key).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			}
		}
	}

	/**
	 * Saves {@code player}'s progress, tells them of any tier it opens, and (0.7.388, Andy: "progress is per group") hands it
	 * on to the rest of their party: whatever one member earns, every member online has.
	 */
	private static void update(ServerPlayer player, Progress now) {
		apply(player, now);
		for (ServerPlayer member : Parties.members(player)) {
			if (member != player) {
				Progress theirs = progress(member);
				Progress merged = theirs.merge(now);
				if (!merged.equals(theirs)) {
					apply(member, merged);
				}
			}
		}
	}

	/**
	 * (0.7.388, Andy: "if you have someone join your group they jump to your progress") {@code taker} has just joined
	 * {@code host}'s party: the party's progress (the furthest of everyone in it, the newcomer's included) becomes everyone's, and
	 * the newcomer steps up to the host's tier if they stood below it.
	 */
	public static void joined(ServerPlayer taker, ServerPlayer host) {
		Progress merged = progress(taker);
		for (ServerPlayer member : Parties.members(host)) {
			merged = merged.merge(progress(member));
		}
		if (!merged.equals(progress(taker))) {
			taker.sendSystemMessage(Component.translatable("message.jaymoskingdoms.tier.party_road").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
		update(taker, merged);
		Tier hosts = of(host);
		if (of(taker).ordinal() < hosts.ordinal() && open(taker, hosts)) {
			set(taker, hosts);
		}
	}

	/** (0.7.388) Back online: a party member who was away takes up what the rest earned meanwhile. */
	private static void catchUp(ServerPlayer player) {
		Progress mine = progress(player), merged = mine;
		for (ServerPlayer member : Parties.members(player)) {
			merged = merged.merge(progress(member));
		}
		if (!merged.equals(mine)) {
			update(player, merged);
		}
	}

	/** Saves {@code player}'s own progress, and tells them of any tier it opens. */
	private static void apply(ServerPlayer player, Progress now) {
		int before = progress(player).open();
		int knew = Knowledge.level(progress(player).feats());
		player.setAttached(PROGRESS, now);
		// (0.7.540) a newly opened tier lifts the attribute caps: put them on as they stand now
		if (now.open() > before) {
			Stats.attributes(player);
		}
		// (0.7.492) a new knowledge level: a chime, a line on the action bar
		Knowledge.risen(player, knew, Knowledge.level(now.feats()));
		for (int i = before + 1; i <= now.open(); i++) {
			Tier tier = Tier.byOrdinal(i);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.tier.unlocked", tier.title().copy().withColor(tier.color))
				.withStyle(ChatFormatting.GOLD));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6F, 1.0F);
			// (0.7.383) the ground changes under the rung (GroundChanges): a hint in the next Tidings
			Post.tidings(player.getUUID(), Component.translatable("tidings.jaymoskingdoms.ground." + tier.key()));
		}
	}

	// ---- for ops -------------------------------------------------------------------------------------------------------

	/** {@code /kingdom tier set|unlock|get}, for ops. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		var set = Commands.argument("players", EntityArgument.players());
		var unlock = Commands.argument("players", EntityArgument.players());
		for (Tier tier : Tier.values()) {
			set.then(Commands.literal(tier.key()).executes(c -> {
				int n = 0;
				for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
					Progress pr = progress(p);
					update(p, new Progress(pr.foes(), pr.feats(), Math.max(pr.unlocked(), tier.ordinal())));
					set(p, tier);
					n++;
				}
				int count = n;
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.tier.set", count, tier.title()), true);
				return n;
			}));
			unlock.then(Commands.literal(tier.key()).executes(c -> {
				int n = 0;
				for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
					Progress pr = progress(p);
					update(p, new Progress(pr.foes(), pr.feats(), tier.ordinal()));
					n++;
				}
				int count = n;
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.tier.unlock", count, tier.title()), true);
				return n;
			}));
		}
		var deed = Commands.argument("players", EntityArgument.players());
		for (int bit : Progress.BITS) {
			deed.then(Commands.literal(Progress.featKey(bit)).executes(c -> {
				int n = 0;
				for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
					feat(p, bit);
					n++;
				}
				int count = n;
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.tier.deed", count, Progress.featKey(bit)), true);
				return n;
			}));
		}
		var floor = Commands.literal("floor");
		for (Tier tier : Tier.values()) {
			floor.then(Commands.literal(tier.key()).executes(c -> {
				setFloor(c.getSource().getServer(), tier.ordinal());
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.tier.floor", tier.title()), true);
				return 1;
			}));
		}
		return Commands.literal("tier").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("set").then(set))
			.then(floor)
			.then(Commands.literal("unlock").then(unlock))
			.then(Commands.literal("deed").then(deed))
			.then(Commands.literal("get").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
				ServerPlayer p = EntityArgument.getPlayer(c, "player");
				Progress pr = progress(p);
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.tier.is", p.getDisplayName(), of(p).title(),
					Tier.byOrdinal(pr.open()).title(), pr.foes()), false);
				return 1;
			})));
	}
}
