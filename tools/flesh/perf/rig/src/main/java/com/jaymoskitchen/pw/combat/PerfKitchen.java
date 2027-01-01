package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.core.LimbBoxes;
import com.jaymoskitchen.pw.core.wounds.Tripped;
import com.jaymoskitchen.pw.power.darktide.DarktideStatus;
import com.jaymoskitchen.ragdoll.LivingRagdolls;
import com.jaymoskitchen.ragdoll.MobRagdolls;
import com.jaymospowers.test.perf.Sums;
import com.mojang.authlib.GameProfile;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only, beside Kitchen's own copy of the fight (it runs only without Jaymo's Powers): where the limbs of every body are and
 * which one a line meets, what a raised guard makes of a blow, and what a bash, a kick and a shove do to whoever is before them.
 */
public final class PerfKitchen {
	private static final List<EntityType<?>> TYPES = List.of(EntityTypes.ZOMBIE, EntityTypes.HUSK, EntityTypes.SKELETON, EntityTypes.WITHER_SKELETON, EntityTypes.PILLAGER,
		EntityTypes.VINDICATOR, EntityTypes.VILLAGER, EntityTypes.PIGLIN, EntityTypes.ENDERMAN, EntityTypes.IRON_GOLEM, EntityTypes.CREEPER, EntityTypes.SPIDER, EntityTypes.WOLF,
		EntityTypes.COW, EntityTypes.HORSE, EntityTypes.PIG, EntityTypes.SHEEP, EntityTypes.POLAR_BEAR, EntityTypes.RAVAGER, EntityTypes.HOGLIN, EntityTypes.CHICKEN);
	private static int made;

	private PerfKitchen() {
	}

	private static ServerPlayer player(final ServerLevel level, final String name) {
		final ServerPlayer player = FakePlayer.get(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
		player.setGameMode(GameType.SURVIVAL);
		player.setAttached(CombatStance.MODE, true);
		return player;
	}

	private static Mob spawn(final ServerLevel level, final EntityType<?> type, final Vec3 at, final float yaw) {
		final Mob body = (Mob) type.create(level, EntitySpawnReason.MOB_SUMMONED);
		body.setBaby(false);
		body.setPersistenceRequired();
		body.setUUID(UUID.nameUUIDFromBytes(("kitchen" + made++).getBytes(StandardCharsets.UTF_8)));
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (body.canUseSlot(slot)) {
				body.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
		stand(body, at, yaw, 0.0F, 0.0F, 0);
		level.addFreshEntity(body);
		body.tickCount = 100;
		body.getRandom().setSeed(4619L);
		return body;
	}

	private static void stand(final LivingEntity body, final Vec3 at, final float yaw, final float look, final float pitch, final int footing) {
		body.snapTo(at.x, at.y, at.z, yaw, pitch);
		body.setYHeadRot(yaw + look);
		body.yBodyRot = yaw;
		body.yBodyRotO = yaw;
		body.setXRot(pitch);
		body.setShiftKeyDown(footing == 1);
		body.setPose(footing == 1 ? Pose.CROUCHING : Pose.STANDING);
		body.setOnGround(footing != 2);
		body.setHealth(body.getMaxHealth());
		body.setDeltaMovement(Vec3.ZERO);
		body.invulnerableTime = 0;
	}

	/** Where every body's limbs are in every stance, and which a line meets first. */
	public static void limbs(final Sums out, final ServerLevel level, final Vec3 middle) {
		final Random draw = new Random(4619);
		for (int i = -1; i < TYPES.size(); i++) {
			final LivingEntity body = i < 0 ? player(level, "flesh_limbs") : spawn(level, TYPES.get(i), middle, 0.0F);
			final String name = "limbs/" + body.getType().toShortString();
			for (int pose = 0; pose < 60; pose++) {
				stand(body, middle, draw.nextFloat() * 360.0F, draw.nextFloat() * 120.0F - 60.0F, draw.nextFloat() * 120.0F - 60.0F, draw.nextInt(3));
				final List<LimbBoxes.Box> boxes = LimbBoxes.of(body);
				out.group(name);
				out.tried("limb poses");
				for (LimbBoxes.Box box : boxes) {
					out.add((long) box.part());
					out.add(box.center());
					out.add(box.axes());
					out.add(box.half());
				}
				out.group(name + "/lines");
				for (int line = 0; line < 120; line++) {
					final Vec3 from = middle.add(draw.nextDouble() * 6 - 3, draw.nextDouble() * 3, draw.nextDouble() * 6 - 3),
						to = middle.add(draw.nextDouble() - 0.5, draw.nextDouble() * body.getBbHeight(), draw.nextDouble() - 0.5);
					for (LimbBoxes.Box box : boxes) {
						out.add(box.clip(from, to));
					}
					out.add(LimbBoxes.crosses(body, from, to) ? 1L : 0L);
					final Integer part = LimbBoxes.aimedPart(body, from, to.subtract(from).normalize());
					out.add(part == null ? -99L : (long) part);
					out.add((long) GuardStances.lineAt(body, to.y));
					out.tried("lines at a body");
				}
			}
			if (i >= 0) {
				body.discard();
			}
		}
	}

	/** Blows at a raised guard: how long held, on which line, from where, by whom: what it's taken for and what's left of the player. */
	public static void guards(final Sums out, final ServerLevel level, final Vec3 middle) throws ReflectiveOperationException {
		final Field left = LivingEntity.class.getDeclaredField("useItemRemaining");
		left.setAccessible(true);
		final ServerPlayer player = player(level, "flesh_guard");
		final int[] met = new int[3];
		for (ItemStack held : new ItemStack[] {new ItemStack(Items.SHIELD), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_AXE)}) {
			for (EntityType<?> type : List.of(EntityTypes.ZOMBIE, EntityTypes.VINDICATOR, EntityTypes.SPIDER, EntityTypes.IRON_GOLEM, EntityTypes.WOLF)) {
				for (int from = 0; from < 360; from += 30) {
					final double way = Math.toRadians(from);
					final Mob foe = spawn(level, type, middle.add(Math.sin(way) * 1.8, 0.0, Math.cos(way) * 1.8), from + 180.0F);
					for (int stance = GuardStances.LOW; stance <= GuardStances.HANGING; stance++) {
						for (int ticks : new int[] {0, 1, 2, 3, 4, 6, 8, 10, 14, 25}) {
							stand(player, middle, 0.0F, 0.0F, 0.0F, 0);
							player.getFoodData().setFoodLevel(20);
							player.setItemInHand(InteractionHand.MAIN_HAND, held.copy());
							GuardStances.set(player, stance);
							player.stopUsingItem();
							player.startUsingItem(InteractionHand.MAIN_HAND);
							if (player.isUsingItem()) {
								left.setInt(player, player.getUseItem().getUseDuration(player) - ticks);
							}
							foe.getRandom().setSeed(ticks * 31L + stance);
							player.getRandom().setSeed(4619L);
							level.getRandom().setSeed(4619L);
							final var source = level.damageSources().mobAttack(foe);
							out.group("guard/" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).getPath() + "/" + type.toShortString());
							out.add((long) Guard.timing(player, source, ticks).ordinal());
							out.add((long) GuardStances.line(player, source));
							out.add((long) GuardStances.form(player));
							out.add(Guard.raised(player) ? 1L : 0L);
							player.hurtServer(level, source, 5.0F);
							final float whole = player.getMaxHealth() - player.getHealth();
							out.add(player.getHealth());
							out.add(player.getDeltaMovement());
							met[whole == 0.0F ? 0 : whole < 4.99F ? 1 : 2]++;
							out.tried("blows at a guard");
						}
					}
					foe.discard();
				}
			}
		}
		out.line("guard: no harm " + met[0] + ", lessened " + met[1] + ", whole " + met[2]);
	}

	/** What each shove does to whoever is before it: harm, push, and whether they're stunned or go down. */
	public static void shoves(final Sums out, final ServerLevel level, final Vec3 middle) {
		for (int i = -1; i < TYPES.size(); i++) {
			for (int what = 0; what < 6; what++) {
				final StringBuilder text = new StringBuilder();
				int down = 0, stunned = 0, moved = 0;
				double harm = 0.0;
				final int times = 12;
				for (int n = 0; n < times; n++) {
					final Mob user = spawn(level, EntityTypes.VINDICATOR, middle.add(0.0, 0.0, -1.4), 0.0F);
					user.setItemInHand(InteractionHand.MAIN_HAND, what == 5 ? ItemStack.EMPTY : new ItemStack(Items.IRON_AXE));
					// (a player isn't in the world, so nothing finds one: a mannequin stands for one's body)
					final LivingEntity body;
					if (i < 0) {
						body = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.MOB_SUMMONED);
						body.setUUID(UUID.nameUUIDFromBytes(("kitchen" + made++).getBytes(StandardCharsets.UTF_8)));
						stand(body, middle, 180.0F, 0.0F, 0.0F, 0);
						level.addFreshEntity(body);
					} else {
						body = spawn(level, TYPES.get(i), middle, 180.0F);
					}
					user.getRandom().setSeed(n);
					body.getRandom().setSeed(n);
					level.getRandom().setSeed(n);
					switch (what) {
						case 0 -> Bash.bash(user, 0.0F);
						case 1 -> Bash.bash(user, 1.0F);
						case 2 -> Bash.kick(user);
						default -> Shove.strike(user);
					}
					final boolean fell = Tripped.tripped(body) || MobRagdolls.isLimp(body) || LivingRagdolls.isLimp(body);
					down += fell ? 1 : 0;
					stunned += DarktideStatus.stunned(body) ? 1 : 0;
					moved += body.getDeltaMovement().lengthSqr() > 1.0E-6 ? 1 : 0;
					harm += body.getMaxHealth() - body.getHealth();
					if (n < 2) {
						text.append(" [").append(Float.toHexString(body.getHealth())).append(' ').append(Double.toHexString(body.getDeltaMovement().x)).append(' ')
							.append(Double.toHexString(body.getDeltaMovement().y)).append(' ').append(Double.toHexString(body.getDeltaMovement().z)).append(']');
					}
					out.tried("shoves");
					user.discard();
					body.discard();
				}
				out.line("shove " + (i < 0 ? "mannequin" : TYPES.get(i).toShortString()) + " " + List.of("bash light", "bash full", "kick", "pommel", "pommel again", "push").get(what)
					+ ": down " + down + ", stunned " + stunned + ", pushed " + moved + " of " + times + ", harm " + harm + text);
			}
		}
	}

	/** {@code owner} shoves whoever is before it, one way after another: the crowd's shoves where Powers isn't there. */
	public static void shove(final LivingEntity owner, final int turn) {
		switch (turn % 3) {
			case 0 -> Shove.strike(owner);
			case 1 -> Bash.kick(owner);
			default -> Bash.bash(owner, 0.5F);
		}
	}

	public static boolean isDown(final LivingEntity body) {
		return Tripped.tripped(body) || MobRagdolls.isLimp(body);
	}
}
