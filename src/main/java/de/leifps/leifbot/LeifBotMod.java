package de.leifps.leifbot;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public final class LeifBotMod implements ModInitializer {
	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(Commands.literal("leifbot")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("spawn")
				.executes(c -> spawn(c, "LeifBot", c.getSource().getPosition()))
				.then(Commands.argument("name", StringArgumentType.word())
					.executes(c -> spawn(c, StringArgumentType.getString(c, "name"), c.getSource().getPosition()))
					.then(Commands.argument("pos", Vec3Argument.vec3())
						.executes(c -> spawn(c, StringArgumentType.getString(c, "name"), Vec3Argument.getVec3(c, "pos"))))))
			.then(Commands.literal("fight")
				.then(Commands.argument("bot", EntityArgument.player())
					.then(Commands.argument("target", EntityArgument.entity()).executes(LeifBotMod::fight))))
			.then(Commands.literal("stop")
				.then(Commands.argument("bot", EntityArgument.player()).executes(c -> {
					bot(c).brain.fight(null);
					return say(c, "steht still.");
				})))
			.then(Commands.literal("kit")
				.then(Commands.argument("player", EntityArgument.player()).executes(c -> {
					kit(EntityArgument.getPlayer(c, "player"));
					return say(c, "Diamantschwert und Diamantrüstung verteilt.");
				})))
			.then(level("leicht", 7, 5))
			.then(level("mittel", 3, 2.5F))
			.then(level("stark", 0, 0.6F))
			.then(Commands.literal("remove").executes(c -> {
				int n = LeifBotPlayer.BOTS.size();
				new ArrayList<>(LeifBotPlayer.BOTS.values()).forEach(LeifBotPlayer::leave);
				return say(c, n + " Bot(s) entfernt.");
			}))));
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> LeifBotPlayer.BOTS.clear());
		if (System.getProperty("leifbot.arena") != null) ArenaRunner.start(System.getProperty("leifbot.arena"));
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> level(String name, int delay, float noise) {
		return Commands.literal(name).then(Commands.argument("bot", EntityArgument.player()).executes(c -> {
			LeifBotPlayer b = bot(c);
			b.brain.reactionDelay = delay;
			b.brain.aimNoise = noise;
			return say(c, b.getPlainTextName() + " spielt jetzt auf Stufe " + name + ".");
		}));
	}

	private static LeifBotPlayer bot(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		if (EntityArgument.getPlayer(c, "bot") instanceof LeifBotPlayer b) return b;
		throw new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(Component.literal("Das ist kein LeifBot.")).create();
	}

	private static int spawn(CommandContext<CommandSourceStack> c, String name, Vec3 pos) {
		if (name.length() > 16 || c.getSource().getServer().getPlayerList().getPlayerByName(name) != null) {
			c.getSource().sendFailure(Component.literal("[LeifBot] Name zu lang oder schon vergeben."));
			return 0;
		}
		kit(LeifBotPlayer.spawn(c.getSource().getServer(), c.getSource().getLevel(), name, pos));
		return say(c, name + " ist da. Kampf starten: /leifbot fight " + name + " <Ziel>");
	}

	private static int fight(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		LeifBotPlayer b = bot(c);
		Entity e = EntityArgument.getEntity(c, "target");
		if (!(e instanceof LivingEntity l) || e == b) {
			c.getSource().sendFailure(Component.literal("[LeifBot] Dieses Ziel geht nicht."));
			return 0;
		}
		b.brain.fight(l);
		return say(c, b.getPlainTextName() + " kämpft gegen " + l.getPlainTextName() + ".");
	}

	private static int say(CommandContext<CommandSourceStack> c, String text) {
		c.getSource().sendSuccess(() -> Component.literal("[LeifBot] " + text), false);
		return 1;
	}

	/** Gleiche Ausrüstung für alle, ohne Verzauberungen. */
	public static void kit(LivingEntity e) {
		if (e instanceof ServerPlayer p) {
			p.getInventory().clearContent();
			p.getInventory().setSelectedSlot(0);
		}
		for (EquipmentSlot s : EquipmentSlot.values()) if (s != EquipmentSlot.BODY && s != EquipmentSlot.SADDLE) e.setItemSlot(s, ItemStack.EMPTY);
		e.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
		e.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
		e.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
		e.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
		e.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
	}
}
