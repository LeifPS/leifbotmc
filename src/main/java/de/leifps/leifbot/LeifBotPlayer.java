package de.leifps.leifbot;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Ein echter Serverspieler, der statt von einem Menschen vom {@link Brain} gesteuert wird. */
public final class LeifBotPlayer extends ServerPlayer {
	public static final Map<UUID, LeifBotPlayer> BOTS = new HashMap<>();

	public final Brain brain = new Brain(this);
	Vec3 pendingMotion;

	private LeifBotPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
		super(server, level, profile, ClientInformation.createDefault());
	}

	public static LeifBotPlayer spawn(MinecraftServer server, ServerLevel level, String name, Vec3 pos) {
		GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name);
		LeifBotPlayer bot = new LeifBotPlayer(server, level, profile);
		FakeConnection connection = new FakeConnection();
		connection.bot = bot;
		bot.snapTo(pos.x, pos.y, pos.z, 0, 0);
		server.getPlayerList().placeNewPlayer(connection, bot, CommonListenerCookie.createInitial(profile, false));
		bot.unsetRemoved();
		bot.teleportTo(pos.x, pos.y, pos.z);
		bot.setDeltaMovement(Vec3.ZERO);
		bot.setHealth(bot.getMaxHealth());
		bot.getFoodData().setFoodLevel(20);
		bot.getFoodData().setSaturation(5);
		bot.setGameMode(GameType.SURVIVAL);
		BOTS.put(bot.getUUID(), bot);
		return bot;
	}

	public void leave() {
		BOTS.remove(getUUID());
		connection.disconnect(Component.literal("LeifBot entfernt"));
	}

	int attackCharge() { return attackStrengthTicker; }

	@Override public boolean isClientAuthoritative() { return false; }

	@Override
	public void tick() {
		if (!isAlive()) {
			super.tick();
			doTick();
			if (deathTime >= 19) leave();
			return;
		}
		if (pendingMotion != null) {
			setDeltaMovement(pendingMotion);
			pendingMotion = null;
		}
		if (tickCount % 10 == 0) {
			connection.resetPosition();
			level().getChunkSource().move(this);
		}
		super.tick();
		brain.tick();
		Vec3 before = position();
		doTick();
		setKnownMovement(position().subtract(before));
	}
}
