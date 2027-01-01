package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.Captains;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Justice;
import com.jaymoskingdoms.Languages;
import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.player.faith.Patrons;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Weapons that remember, and relics that wake (Andy's picks A7 and A8, after Fable).
 * <p>
 * <b>The tally</b> (q49): a player's weapon counts what it has done: people, innocents, downed foes spared (put down by
 * it and left to come to), beasts, monsters, undead, captains and bosses, and the days it has been carried. At
 * {@value #NAMED_AT} of one kind it earns a name of its own (unless someone named it already). Three innocents leave a
 * stain that never washes; a merciful blade (spared {@value #POLISH_SPARED}, never an innocent) keeps a polish; every
 * captain leaves a notch in the edge. The marks are drawn on the vanilla swords and axes (custom_model_data string 0,
 * {@code tools/gen_weapon_marks.py}), in the inventory and in hand; every weapon shows its tally in its tooltip.
 * <p>
 * <b>Waking relics</b> (q51): each relic ({@link Relics}) carries three virtues, drawn from a pool of twenty deeds. Do the
 * deed often enough with it (in hand, or worn for armour) and that virtue wakes, a small passive of its own: a glow and a
 * sound, no words. What wakes each is carved on it as a hint in the old tongue, read only by those who know it
 * ({@link Languages.Tongue#OLD}).
 */
public final class WeaponDeeds {
	/** A weapon earns a name at this many of one kind; three innocents stain it; this many spared (and no innocents) polish it; notches drawn at most. */
	static final int NAMED_AT = 25, STAIN_AT = 3, POLISH_SPARED = 5, NOTCHES = 5;
	/** How often held weapons and worn relics are looked at (ticks); MEND's repair comes this often; a downed foe is watched this long. */
	static final int EVERY = 20, MEND_EVERY = 20 * 30;
	static final long WATCH_DOWN = 20L * 60 * 20, NEVER_DOWN = 20L * 60;
	/** Giants have this much health or more; a kill under a third of your own health is desperate. */
	static final float GIANT = 40.0F, DESPERATE = 1.0F / 3.0F;
	/** HEARTY's heal on a kill; FED's food on a kill. */
	static final float HEARTY_HEAL = 2.0F;
	static final int FED_FOOD = 1;
	static final float FED_SATURATION = 0.5F;
	/** The kinds the tally shows, in order. */
	/** A virtue waking: its glow's colour. */
	static final int WAKE_COLOR = 0xFFE9B0;
	public static final List<String> KINDS_SHOWN = List.of("people", "innocents", "spared", "beasts", "monsters", "undead", "captains", "days");

	/** What a weapon has done: its own id, its counts (keys starting "_" are bookkeeping), a relic's virtues ("deed:needs:virtue"), which have woken (bits), who has read its carvings. */
	public record Tally(String id, Map<String, Integer> counts, List<String> virtues, int woken, List<String> readers) {
		static final Codec<Tally> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("id").forGetter(Tally::id),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("counts", Map.of()).forGetter(Tally::counts),
			Codec.STRING.listOf().optionalFieldOf("virtues", List.of()).forGetter(Tally::virtues),
			Codec.INT.optionalFieldOf("woken", 0).forGetter(Tally::woken),
			Codec.STRING.listOf().optionalFieldOf("readers", List.of()).forGetter(Tally::readers)).apply(i, Tally::new));
		static final StreamCodec<io.netty.buffer.ByteBuf, Tally> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Tally::id,
			ByteBufCodecs.<io.netty.buffer.ByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), Tally::counts,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Tally::virtues,
			ByteBufCodecs.VAR_INT, Tally::woken,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Tally::readers,
			Tally::new);

		public int count(String kind) {
			return counts.getOrDefault(kind, 0);
		}

		Tally with(Map<String, Integer> c) {
			return new Tally(id, Map.copyOf(c), virtues, woken, readers);
		}
	}

	/** The small passives a relic's virtue wakes. */
	public enum Virtue {
		NIGHT_EYE, SWIFT, SPRING, DEEP_BREATH, HASTE, LUCK, MEND, FIRE_WARD, WARD, HEARTY, FED;

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		static @Nullable Virtue of(String key) {
			for (Virtue v : values()) {
				if (v.key().equals(key)) {
					return v;
				}
			}
			return null;
		}
	}

	/** The twenty deeds a relic's virtues ask for: the count kept, about how many wake it, and the virtue it wakes. */
	enum Deed {
		PEOPLE(15, Virtue.WARD), BEASTS(30, Virtue.FED), MONSTERS(40, Virtue.LUCK), UNDEAD(30, Virtue.HEARTY), SPARED(5, Virtue.HEARTY),
		CAPTAINS(3, Virtue.WARD), DAYS(20, Virtue.MEND), NIGHT(25, Virtue.NIGHT_EYE), RAIN(15, Virtue.SWIFT), MOUNTED(15, Virtue.SWIFT),
		DESPERATE(5, Virtue.WARD), NETHER(25, Virtue.FIRE_WARD), DEEP(25, Virtue.HASTE), GIANTS(5, Virtue.SPRING), BARE(15, Virtue.SPRING),
		WATER(10, Virtue.DEEP_BREATH), ILLAGERS(15, Virtue.LUCK), WILD(30, Virtue.FED), BURNING(10, Virtue.FIRE_WARD), SNEAK(10, Virtue.NIGHT_EYE);

		final int needs;
		final Virtue virtue;

		Deed(int needs, Virtue virtue) {
			this.needs = needs;
			this.virtue = virtue;
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public static DataComponentType<Tally> TALLY;

	/** A person a player's weapon struck, watched to see whether they go down and come to again: spared. */
	private record Watch(UUID player, String weapon, ResourceKey<Level> dimension, long at, boolean down) {
	}

	private static final Map<UUID, Watch> WATCHED = new HashMap<>();

	private WeaponDeeds() {
	}

	public static void register() {
		TALLY = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("weapon_tally"),
			DataComponentType.<Tally>builder().persistent(Tally.CODEC).networkSynchronized(Tally.STREAM_CODEC).build());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			struck(entity, source);
			return true;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register(WeaponDeeds::died);
		ServerTickEvents.END_SERVER_TICK.register(WeaponDeeds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WATCHED.clear());
	}

	// ---- which stacks keep a tally --------------------------------------------------------------------------------------

	/** A weapon (anything that strikes, a bow or crossbow) or any relic. */
	static boolean kept(@Nullable ItemStack stack) {
		return stack != null && !stack.isEmpty()
			&& (stack.has(DataComponents.WEAPON) || stack.getItem() instanceof ProjectileWeaponItem || Relics.passive(stack) != null);
	}

	public static @Nullable Tally tally(ItemStack stack) {
		return TALLY == null ? null : stack.get(TALLY);
	}

	/** {@code stack}'s tally, started now if it has none. */
	private static Tally start(ItemStack stack, MinecraftServer server) {
		Tally t = stack.get(TALLY);
		if (t == null) {
			t = new Tally(UUID.randomUUID().toString(), Map.of("_day", (int) Patrons.today(server)), List.of(), 0, List.of());
			stack.set(TALLY, t);
		}
		return t;
	}

	/** The weapon in {@code player}'s things with this id. */
	private static @Nullable ItemStack find(ServerPlayer player, String id) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			Tally t = s.isEmpty() ? null : tally(s);
			if (t != null && t.id.equals(id)) {
				return s;
			}
		}
		return null;
	}

	/** The weapon behind a blow of {@code player}'s: the one in hand, or the bow an arrow came from. */
	private static @Nullable ItemStack weapon(ServerPlayer player, DamageSource source) {
		Entity direct = source.getDirectEntity();
		if (direct == player) {
			ItemStack hand = player.getMainHandItem();
			return kept(hand) ? hand : null;
		}
		if (direct instanceof AbstractArrow arrow) {
			ItemStack from = arrow.getWeaponItem();
			Tally t = from == null || from.isEmpty() ? null : tally(from);
			return t == null ? null : find(player, t.id);
		}
		return null;
	}

	// ---- counting -------------------------------------------------------------------------------------------------------

	private static void struck(LivingEntity victim, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer player) || player == victim || !Justice.person(victim) || !victim.isAlive()
			|| Downed.isDowned(victim) || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		ItemStack weapon = weapon(player, source);
		if (weapon != null) {
			WATCHED.put(victim.getUUID(), new Watch(player.getUUID(), start(weapon, level.getServer()).id, level.dimension(), level.getGameTime(), false));
		}
	}

	private static void died(LivingEntity victim, DamageSource source) {
		WATCHED.remove(victim.getUUID());
		if (!(source.getEntity() instanceof ServerPlayer player) || player == victim || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		List<String> kinds = new ArrayList<>();
		boolean beast = false;
		if (Justice.person(victim)) {
			kinds.add("people");
		} else if (victim.is(EntityTypeTags.UNDEAD)) {
			kinds.add("undead");
		} else if (victim instanceof Enemy) {
			kinds.add("monsters");
		} else if (victim instanceof Animal || victim instanceof AgeableMob) {
			kinds.add("beasts");
			beast = true;
		}
		if (Captains.is(victim) || BossBars.boss(victim)) {
			kinds.add("captains");
		}
		if (kinds.isEmpty()) {
			return;
		}
		List<String> deeds = beast ? List.of() : deeds(level, player, victim);
		ItemStack weapon = weapon(player, source);
		if (weapon != null) {
			count(player, weapon, kinds, deeds);
			onKill(player, weapon);
		}
		// worn relics remember their wearer's kills too
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack worn = player.getItemBySlot(slot);
			if (Relics.passive(worn) != null) {
				count(player, worn, kinds, deeds);
				onKill(player, worn);
			}
		}
	}

	/** The relic deeds a kill counts for (beasts count for none of these). */
	private static List<String> deeds(ServerLevel level, ServerPlayer player, LivingEntity victim) {
		List<String> out = new ArrayList<>();
		if (level.isDarkOutside()) {
			out.add("night");
		}
		if (level.isRainingAt(player.blockPosition())) {
			out.add("rain");
		}
		if (player.isPassenger()) {
			out.add("mounted");
		}
		if (player.getHealth() < player.getMaxHealth() * DESPERATE) {
			out.add("desperate");
		}
		if (level.dimension() == Level.NETHER) {
			out.add("nether");
		}
		if (player.getY() < 0) {
			out.add("deep");
		}
		if (victim.getMaxHealth() >= GIANT) {
			out.add("giants");
		}
		boolean bare = true;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			bare &= player.getItemBySlot(slot).isEmpty();
		}
		if (bare) {
			out.add("bare");
		}
		if (player.isInWater()) {
			out.add("water");
		}
		if (victim instanceof Raider) {
			out.add("illagers");
		}
		if (Factions.at(level.getServer(), level, victim.blockPosition()) == null) {
			out.add("wild");
		}
		if (victim.isOnFire()) {
			out.add("burning");
		}
		if (player.isShiftKeyDown()) {
			out.add("sneak");
		}
		return out;
	}

	/** From {@link Justice}: {@code killer} murdered an innocent; the weapon that did it remembers. */
	public static void innocent(ServerPlayer killer, DamageSource source) {
		ItemStack weapon = weapon(killer, source);
		if (weapon != null) {
			count(killer, weapon, List.of("innocents"), List.of());
		}
	}

	/** Adds a kill's kinds (and a relic's deeds) to {@code stack}'s tally, then sees what it has earned. */
	private static void count(ServerPlayer player, ItemStack stack, List<String> kinds, List<String> deeds) {
		Tally t = start(stack, player.level().getServer());
		Map<String, Integer> c = new HashMap<>(t.counts);
		for (String k : kinds) {
			c.merge(k, 1, Integer::sum);
		}
		if (Relics.passive(stack) != null) {
			for (String d : deeds) {
				c.merge(d, 1, Integer::sum);
			}
		}
		stack.set(TALLY, t.with(c));
		earned(player, stack, kinds);
	}

	/** A name at {@value #NAMED_AT} of a kind, the marks drawn, and a relic's virtues woken. */
	private static void earned(ServerPlayer player, ItemStack stack, List<String> just) {
		Tally t = stack.get(TALLY);
		if (t == null) {
			return;
		}
		boolean relic = Relics.passive(stack) != null;
		if (!relic && t.count("_named") == 0 && !stack.has(DataComponents.CUSTOM_NAME)) {
			for (String kind : just) {
				if (KINDS_SHOWN.contains(kind) && t.count(kind) >= NAMED_AT) {
					int variant = Math.floorMod(t.id.hashCode(), 3);
					stack.set(DataComponents.CUSTOM_NAME, Component.translatable("deeds.jaymoskingdoms.name." + kind + "." + variant)
						.withStyle(style -> style.withItalic(false).withColor(kind.equals("innocents") ? ChatFormatting.DARK_RED : ChatFormatting.GOLD)));
					Map<String, Integer> c = new HashMap<>(t.counts);
					c.put("_named", 1);
					t = t.with(c);
					stack.set(TALLY, t);
					player.level().playSound(null, player.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.25F, 1.8F);
					break;
				}
			}
		}
		marks(stack, t);
		if (relic) {
			wake(player, stack);
		}
	}

	/** The stain, the polish and the notches, for the drawn marks (custom_model_data string 0) on the vanilla swords and axes. */
	private static void marks(ItemStack stack, Tally t) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		String path = id.getPath();
		if (!id.getNamespace().equals("minecraft") || !(path.endsWith("_sword") || path.endsWith("_axe"))) {
			return;
		}
		String state = stained(t) ? "stain" : polished(t) ? "polish" : "plain";
		int notches = Math.min(NOTCHES, t.count("captains"));
		CustomModelData was = stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
		List<String> strings = state.equals("plain") && notches == 0 ? List.of() : List.of("deeds_" + state + "_" + notches);
		if (!strings.equals(was.strings())) {
			stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(was.floats(), was.flags(), strings, was.colors()));
		}
	}

	public static boolean stained(Tally t) {
		return t.count("innocents") >= STAIN_AT;
	}

	public static boolean polished(Tally t) {
		return !stained(t) && t.count("innocents") == 0 && t.count("spared") >= POLISH_SPARED;
	}

	// ---- relics' virtues ------------------------------------------------------------------------------------------------

	/** Three virtues for a relic, from three different deeds waking three different passives. */
	private static void virtues(ItemStack stack, MinecraftServer server, RandomSource random) {
		Tally t = start(stack, server);
		if (!t.virtues.isEmpty()) {
			return;
		}
		List<Deed> pool = new ArrayList<>(List.of(Deed.values()));
		List<String> picked = new ArrayList<>();
		List<Virtue> used = new ArrayList<>();
		while (picked.size() < 3 && !pool.isEmpty()) {
			Deed d = pool.remove(random.nextInt(pool.size()));
			if (used.contains(d.virtue)) {
				continue;
			}
			used.add(d.virtue);
			int needs = Math.max(2, Math.round(d.needs * (0.8F + random.nextFloat() * 0.4F)));
			picked.add(d.key() + ":" + needs + ":" + d.virtue.key());
		}
		stack.set(TALLY, new Tally(t.id, t.counts, List.copyOf(picked), 0, t.readers));
	}

	/** Wakes whatever virtues {@code stack}'s deeds have earned: a glow and a sound, no words. */
	private static void wake(ServerPlayer player, ItemStack stack) {
		Tally t = stack.get(TALLY);
		if (t == null || t.virtues.isEmpty()) {
			return;
		}
		int woken = t.woken;
		for (int i = 0; i < t.virtues.size(); i++) {
			String[] v = t.virtues.get(i).split(":");
			if ((woken & (1 << i)) == 0 && v.length == 3 && t.count(v[0]) >= Integer.parseInt(v[1])) {
				woken |= 1 << i;
			}
		}
		if (woken == t.woken) {
			return;
		}
		stack.set(TALLY, new Tally(t.id, t.counts, t.virtues, woken, t.readers));
		ServerLevel level = player.level();
		// an orb of light round the bearer, the carving's marks drawn into it
		Fx.orb(level, player.position().add(0.0, 1.0, 0.0), 0.9F, WAKE_COLOR, 30);
		level.sendParticles(Fx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 16, 0.5, 0.7, 0.5, 0.04);
		level.sendParticles(Fx.GLYPH, player.getX(), player.getY() + 1.2, player.getZ(), 30, 0.6, 0.6, 0.6, 0.6);
		level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, player.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.5F, 1.4F);
	}

	/** The woken virtues {@code stack} carries. */
	static List<Virtue> awake(ItemStack stack) {
		Tally t = tally(stack);
		List<Virtue> out = new ArrayList<>();
		if (t == null) {
			return out;
		}
		for (int i = 0; i < t.virtues.size(); i++) {
			String[] v = t.virtues.get(i).split(":");
			Virtue virtue = v.length == 3 ? Virtue.of(v[2]) : null;
			if ((t.woken & (1 << i)) != 0 && virtue != null) {
				out.add(virtue);
			}
		}
		return out;
	}

	private static void onKill(ServerPlayer player, ItemStack stack) {
		if (Relics.passive(stack) == null || !ItemBonds.works(player, stack)) {
			return;
		}
		for (Virtue v : awake(stack)) {
			if (v == Virtue.HEARTY) {
				player.heal(HEARTY_HEAL);
			} else if (v == Virtue.FED) {
				player.getFoodData().eat(FED_FOOD, FED_SATURATION);
			}
		}
	}

	/** The passives of woken virtues, refreshed while the relic is held (weapons) or worn (armour). */
	private static void held(ServerPlayer player, ItemStack stack, boolean mend) {
		if (!ItemBonds.works(player, stack)) {
			return;
		}
		for (Virtue v : awake(stack)) {
			switch (v) {
				case NIGHT_EYE -> player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, true, false, true));
				case SWIFT -> player.addEffect(new MobEffectInstance(MobEffects.SPEED, EVERY + 40, 0, true, false, true));
				case SPRING -> player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, EVERY + 40, 0, true, false, true));
				case HASTE -> player.addEffect(new MobEffectInstance(MobEffects.HASTE, EVERY + 40, 0, true, false, true));
				case LUCK -> player.addEffect(new MobEffectInstance(MobEffects.LUCK, EVERY + 40, 0, true, false, true));
				case DEEP_BREATH -> {
					if (player.isInWater()) {
						player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, EVERY + 40, 0, true, false, true));
					}
				}
				case FIRE_WARD -> {
					if (player.isOnFire() || player.isInLava()) {
						player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, EVERY + 40, 0, true, false, true));
					}
				}
				case WARD -> {
					if (player.getHealth() < player.getMaxHealth() * DESPERATE) {
						player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, EVERY + 40, 0, true, false, true));
					}
				}
				case MEND -> {
					if (mend && stack.isDamaged()) {
						stack.setDamageValue(stack.getDamageValue() - 1);
					}
				}
				default -> {
				}
			}
		}
	}

	// ---- every second ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		boolean mend = server.getTickCount() % MEND_EVERY == 0;
		int today = (int) Patrons.today(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator()) {
				continue;
			}
			ItemStack hand = player.getMainHandItem();
			if (kept(hand)) {
				start(hand, server);
			}
			boolean old = Languages.speaks(player, Languages.Tongue.OLD);
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				ItemStack s = player.getInventory().getItem(i);
				Tally t = s.isEmpty() ? null : tally(s);
				if (t == null) {
					continue;
				}
				if (t.count("_day") != today) {
					// a day carried
					Map<String, Integer> c = new HashMap<>(t.counts);
					c.put("_day", today);
					c.merge("days", 1, Integer::sum);
					s.set(TALLY, t.with(c));
					earned(player, s, List.of("days"));
					t = s.get(TALLY);
				}
				if (old && t != null && !t.virtues.isEmpty() && !t.readers.contains(player.getStringUUID())) {
					List<String> readers = new ArrayList<>(t.readers);
					readers.add(player.getStringUUID());
					s.set(TALLY, new Tally(t.id, t.counts, t.virtues, t.woken, List.copyOf(readers)));
				}
			}
			if (Relics.passive(hand) != null && Relics.passive(hand).weapon) {
				virtues(hand, server, player.getRandom());
				held(player, hand, mend);
			}
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack worn = player.getItemBySlot(slot);
				if (Relics.passive(worn) != null) {
					virtues(worn, server, player.getRandom());
					held(player, worn, mend);
				}
			}
		}
		watch(server);
	}

	/** The struck who went down: if they come to again, the weapon that put them down spared them. */
	private static void watch(MinecraftServer server) {
		if (WATCHED.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Watch> e : new ArrayList<>(WATCHED.entrySet())) {
			Watch w = e.getValue();
			ServerLevel level = server.getLevel(w.dimension);
			Entity who = level == null ? null : level.getEntity(e.getKey());
			long now = server.overworld().getGameTime();
			if (who == null) {
				if (now - w.at > WATCH_DOWN) {
					WATCHED.remove(e.getKey());
				}
				continue;
			}
			if (!who.isAlive()) {
				WATCHED.remove(e.getKey());
			} else if (Downed.isDowned(who)) {
				if (!w.down) {
					WATCHED.put(e.getKey(), new Watch(w.player, w.weapon, w.dimension, now, true));
				} else if (now - w.at > WATCH_DOWN) {
					WATCHED.remove(e.getKey());
				}
			} else if (w.down) {
				WATCHED.remove(e.getKey());
				ServerPlayer player = server.getPlayerList().getPlayer(w.player);
				ItemStack weapon = player == null ? null : find(player, w.weapon);
				if (weapon != null) {
					count(player, weapon, List.of("spared"), List.of());
				}
			} else if (now - w.at > NEVER_DOWN) {
				WATCHED.remove(e.getKey());
			}
		}
	}

	// ---- for the tooltip --------------------------------------------------------------------------------------------------

	/** Virtue {@code i}'s carving, as {@code viewer} sees it: plain if they have read it in the old tongue, else old words. */
	public static Component carving(Tally t, int i, @Nullable String viewer) {
		String[] v = t.virtues.get(i).split(":");
		String deed = v.length == 3 ? v[0] : "people";
		if (viewer != null && t.readers.contains(viewer)) {
			return Component.translatable("tooltip.jaymoskingdoms.deeds.carving", Component.translatable("deeds.jaymoskingdoms.hint." + deed))
				.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
		}
		return Component.translatable("tooltip.jaymoskingdoms.deeds.carving", Languages.garble(Languages.Tongue.OLD, t.id.hashCode() * 31L + i))
			.withStyle(ChatFormatting.DARK_GRAY);
	}

	/** Virtue {@code i}'s key, if it has woken; null while it sleeps. */
	public static @Nullable String woken(Tally t, int i) {
		String[] v = t.virtues.get(i).split(":");
		return (t.woken & (1 << i)) != 0 && v.length == 3 ? v[2] : null;
	}
}
