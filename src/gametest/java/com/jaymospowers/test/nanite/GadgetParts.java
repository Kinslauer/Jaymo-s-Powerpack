package com.jaymospowers.test.nanite;

import java.util.Locale;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.item.NanoItems;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The nanite gadgets (NANOTECH_ONLY=gadgets): Nanite Foam thrown at the ground, at a mob, into lava and water and out of
 * a dispenser, and crumbling a minute later; Mending Nanites knitting a worn pickaxe in the other hand back together;
 * Medical Nanites clearing poison, wither and hunger and healing.
 */
@SuppressWarnings("UnstableApiUsage")
final class GadgetParts {
	private GadgetParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int X = -8000;

	private static ServerPlayer player(final MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	private static void clear(final TestServerContext server) {
		server.runCommand("fill " + (X - 12) + " " + (GROUND - 5) + " -8 " + (X + 12) + " " + (GROUND - 1) + " 24 minecraft:grass_block");
		server.runCommand("fill " + (X - 12) + " " + GROUND + " -8 " + (X + 12) + " " + (GROUND + 12) + " 24 minecraft:air");
		server.runCommand("kill @e[type=!player]");
	}

	/** How many blocks of foam there are around here (and where the lowest and highest are). */
	private static String foam(final TestServerContext server) {
		final String[] out = {""};
		server.runOnServer(s -> {
			final ServerLevel level = s.overworld();
			int count = 0;
			int low = Integer.MAX_VALUE;
			int high = Integer.MIN_VALUE;
			for (BlockPos pos : BlockPos.betweenClosed(X - 12, GROUND - 5, -8, X + 12, GROUND + 12, 24)) {
				if (level.getBlockState(pos).is(NanoBlocks.NANITE_FOAM)) {
					count++;
					low = Math.min(low, pos.getY() - GROUND);
					high = Math.max(high, pos.getY() - GROUND);
				}
			}
			out[0] = count + " blocks of foam" + (count > 0 ? " (from y " + low + " to " + high + ")" : "");
		});
		return out[0];
	}

	private static void look(final ClientGameTestContext context, final double x, final double y, final double z) {
		final float[] angles = new float[2];
		context.runOnClient(client -> {
			final Vec3 eye = client.player.getEyePosition();
			final double dx = x - eye.x;
			final double dy = y - eye.y;
			final double dz = z - eye.z;
			angles[0] = (float) Math.toDegrees(Math.atan2(-dx, dz));
			angles[1] = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		});
		context.getInput().lookAt(angles[0], angles[1]);
		context.waitTicks(3);
	}

	private static void throwFoam(final ClientGameTestContext context, final String clip, final int frames) {
		context.getInput().pressKey(options -> options.keyUse);
		for (int frame = 0; frame < frames; frame++) {
			ActionScreenshots.snap(context, String.format("clip-%s-%02d", clip, frame));
		}
	}

	static void gadgets(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 0.5));
		context.waitTicks(30);
		clear(server);
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		server.runCommand("effect clear @a");
		server.runCommand("time set noon");
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});

		// their recipes, and the recipe-book unlocks for them
		server.runOnServer(s -> {
			for (String name : new String[] {"nanite_foam", "mending_nanites", "medical_nanites"}) {
				final boolean recipe = s.getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,
					net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymosnanites", name))).isPresent();
				final boolean unlock = s.getAdvancements().get(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymosnanites",
					"recipes/" + (name.equals("mending_nanites") ? "tools/" : "misc/") + name)) != null;
				System.out.printf("[nanotech-test] gadgets: %s recipe loaded: %s, its unlock: %s%n", name, recipe, unlock);
			}
		});
		// the icons, in the hotbar
		server.runCommand("item replace entity @p hotbar.0 with jaymosnanites:nanite_foam 16");
		server.runCommand("item replace entity @p hotbar.1 with jaymosnanites:mending_nanites");
		server.runCommand("item replace entity @p hotbar.2 with jaymosnanites:medical_nanites 8");
		server.runCommand("item replace entity @p hotbar.3 with jaymosnanites:seed_nanites 32");
		server.runCommand("item replace entity @p hotbar.4 with jaymosnanites:nanite_magnet");
		server.runCommand("item replace entity @p hotbar.5 with jaymosnanites:nanites");
		context.runOnClient(client -> ActionScreenshots.setHud(client, true));
		context.waitTicks(5);
		ActionScreenshots.snap(context, "gadgets-hotbar");
		context.runOnClient(client -> ActionScreenshots.setHud(client, false));
		server.runCommand("clear @a");

		// ---- Nanite Foam
		server.runCommand("item replace entity @p weapon.mainhand with jaymosnanites:nanite_foam 16");
		// 1. at the ground a few blocks ahead
		ActionScreenshots.lookFrom(X + 5.5, GROUND + 3.0, 1.0, X + 0.5, GROUND + 0.5, 5.5);
		look(context, X + 0.5, GROUND, 6.5);
		throwFoam(context, "foam-ground", 24);
		System.out.printf("[nanotech-test] gadgets: foam thrown at the ground: %s; the can %s%n", foam(server),
			context.computeOnClient(client -> client.player.getMainHandItem().getCount() + " left"));
		// 2. at a husk standing there: a shell round it, and it doesn't suffocate
		server.runCommand("summon minecraft:husk " + (X + 4) + " " + GROUND + " 6 {NoAI:1b,PersistenceRequired:1b,Tags:[\"foamhusk\"]}");
		context.waitTicks(5);
		ActionScreenshots.lookFrom(X + 8.5, GROUND + 2.5, 2.0, X + 4.0, GROUND + 1.0, 6.0);
		look(context, X + 4.0, GROUND + 1.0, 6.0);
		context.waitTicks(4);
		throwFoam(context, "foam-husk", 20);
		context.waitTicks(40);
		server.runOnServer(s -> s.overworld().getEntitiesOfClass(LivingEntity.class, new AABB(X - 12, GROUND - 5, -8, X + 12, GROUND + 12, 24),
			e -> e.getType() == net.minecraft.world.entity.EntityTypes.HUSK).forEach(husk -> System.out.printf(Locale.ROOT,
				"[nanotech-test] gadgets: foam thrown at a husk: %s; the husk's health %.1f of %.1f, inside a block: %s%n", foam(server),
				husk.getHealth(), husk.getMaxHealth(), husk.isInWall())));
		// 3. into a lava pool and a pond: plugged from the top
		server.runCommand("fill " + (X - 6) + " " + (GROUND - 2) + " 5 " + (X - 4) + " " + (GROUND - 1) + " 7 minecraft:lava");
		server.runCommand("fill " + (X - 10) + " " + (GROUND - 2) + " 5 " + (X - 8) + " " + (GROUND - 1) + " 7 minecraft:water");
		context.waitTicks(5);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X - 4.5, GROUND, 3.0));
		context.waitTicks(10);
		ActionScreenshots.lookFrom(X - 1.5, GROUND + 3.5, 2.5, X - 6.5, GROUND - 0.5, 6.0);
		// (aimed at the far side: a can thrown down drops short, into the middle)
		look(context, X - 4.5, GROUND - 1.0, 7.5);
		throwFoam(context, "foam-lava", 20);
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X - 8.5, GROUND, 3.0));
		context.waitTicks(10);
		look(context, X - 8.5, GROUND - 1.0, 7.5);
		throwFoam(context, "foam-water", 12);
		server.runOnServer(s -> {
			final ServerLevel level = s.overworld();
			int lava = 0;
			int water = 0;
			for (BlockPos pos : BlockPos.betweenClosed(X - 11, GROUND - 2, 4, X - 3, GROUND - 1, 8)) {
				lava += level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.LAVA) ? 1 : 0;
				water += level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.WATER) ? 1 : 0;
			}
			System.out.printf("[nanotech-test] gadgets: foam into lava and water: %s; lava left %d of 18, water left %d of 18%n", foam(server), lava,
				water);
		});
		// 4. out of a dispenser
		server.runCommand("setblock " + (X + 8) + " " + GROUND + " 16 minecraft:dispenser[facing=north]");
		server.runCommand("item replace block " + (X + 8) + " " + GROUND + " 16 container.0 with jaymosnanites:nanite_foam 2");
		server.runCommand("setblock " + (X + 9) + " " + GROUND + " 16 minecraft:redstone_block");
		context.waitTicks(40);
		System.out.printf("[nanotech-test] gadgets: a dispenser fired one: %s%n", foam(server));
		// 5. a minute later it has all crumbled away (the game's clock run fast through it)
		FixedCamera.active = false;
		final long before = server.computeOnServer(s -> s.overworld().getGameTime());
		server.runCommand("tick sprint 1500");
		for (int wait = 0; wait < 200 && server.computeOnServer(s -> s.overworld().getGameTime()) - before < 1500; wait++) {
			context.waitTicks(10);
		}
		context.waitTicks(10);
		System.out.printf("[nanotech-test] gadgets: after a minute and a quarter: %s%n", foam(server));
		clear(server);

		// ---- Mending Nanites: a worn diamond pickaxe in the other hand
		server.runCommand("clear @a");
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NanoItems.MENDING_NANITES));
			final ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
			pick.setDamageValue(1200);
			p.setItemInHand(InteractionHand.OFF_HAND, pick);
		});
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 10", X + 0.5, GROUND, 0.5));
		context.waitTicks(10);
		ActionScreenshots.lookFrom(X + 0.9, GROUND + 1.3, 2.4, X + 0.5, GROUND + 0.95, 0.5);
		context.waitTicks(3);
		context.getInput().holdKey(options -> options.keyUse);
		for (int frame = 0; frame < 30; frame++) {
			ActionScreenshots.snap(context, String.format("clip-mending-%02d", frame));
		}
		FixedCamera.active = false;
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, true);
		});
		for (int frame = 0; frame < 20; frame++) {
			ActionScreenshots.snap(context, String.format("clip-mending-first-%02d", frame));
		}
		context.waitTicks(200);
		context.getInput().releaseKey(options -> options.keyUse);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			System.out.printf("[nanotech-test] gadgets: mending a diamond pickaxe worn 1200 of 1561: now worn %d; the vial used %d of %d; still mending: %s%n",
				p.getOffhandItem().getDamageValue(), p.getMainHandItem().getDamageValue(), p.getMainHandItem().getMaxDamage(), p.isUsingItem());
		});
		// nothing worn in the other hand: it says so
		server.runCommand("item replace entity @p weapon.offhand with minecraft:stone");
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		server.runOnServer(s -> System.out.printf("[nanotech-test] gadgets: mending a stone: using it %s%n", player(s).isUsingItem()));

		// ---- Medical Nanites: poisoned, withering, hungry and hurt
		server.runCommand("clear @a");
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NanoItems.MEDICAL_NANITES, 4));
			p.setHealth(10.0F);
			p.addEffect(new MobEffectInstance(MobEffects.POISON, 400, 0));
			p.addEffect(new MobEffectInstance(MobEffects.WITHER, 400, 0));
			p.addEffect(new MobEffectInstance(MobEffects.HUNGER, 400, 1));
			p.addEffect(new MobEffectInstance(MobEffects.SPEED, 400, 0));
			p.getFoodData().setFoodLevel(20);
		});
		context.waitTicks(5);
		ActionScreenshots.lookFrom(X + 0.5, GROUND + 1.4, 3.0, X + 0.5, GROUND + 1.0, 0.5);
		context.waitTicks(3);
		// (one capsule: held just long enough to swallow it, then a moment to film the nanites going in)
		context.getInput().holdKey(options -> options.keyUse);
		final int[] count = {4};
		for (int frame = 0; frame < 36; frame++) {
			if (count[0] == 4) {
				context.runOnClient(client -> count[0] = client.player.getMainHandItem().getCount());
				if (count[0] < 4) {
					context.getInput().releaseKey(options -> options.keyUse);
				}
			}
			ActionScreenshots.snap(context, String.format("clip-medical-%02d", frame));
		}
		context.getInput().releaseKey(options -> options.keyUse);
		FixedCamera.active = false;
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			final StringBuilder effects = new StringBuilder();
			for (MobEffectInstance effect : p.getActiveEffects()) {
				effects.append(effects.isEmpty() ? "" : ", ").append(effect.getEffect().value().getDisplayName().getString());
			}
			System.out.printf(Locale.ROOT, "[nanotech-test] gadgets: swallowed one of four Medical Nanites (with a full stomach): health %.1f (was 10), effects now [%s], %d left%n",
				p.getHealth(), effects, p.getMainHandItem().getCount());
		});
		context.waitTicks(200);
		server.runOnServer(s -> System.out.printf(Locale.ROOT, "[nanotech-test] gadgets: ten seconds later: health %.1f%n", player(s).getHealth()));
		server.runCommand("clear @a");
		server.runCommand("effect clear @a");
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
	}
}
