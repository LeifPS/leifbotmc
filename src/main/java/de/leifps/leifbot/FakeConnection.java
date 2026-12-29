package de.leifps.leifbot;

import io.netty.channel.ChannelFutureListener;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;

/** Verbindung ohne Netzwerk. Rückstoß kommt wie bei einem echten Client als Paket an. */
final class FakeConnection extends Connection {
	LeifBotPlayer bot;
	private boolean closed;

	FakeConnection() { super(PacketFlow.SERVERBOUND); }

	@Override
	public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
		if (bot != null && packet instanceof ClientboundSetEntityMotionPacket m && m.id() == bot.getId()) bot.pendingMotion = m.movement();
	}

	@Override public void send(Packet<?> packet) { send(packet, null, true); }
	@Override public void send(Packet<?> packet, ChannelFutureListener listener) { send(packet, listener, true); }
	@Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> protocol, T listener) {}
	@Override public void setupOutboundProtocol(ProtocolInfo<?> protocol) {}
	@Override public void runOnceConnected(Consumer<Connection> action) {}
	@Override public void flushChannel() {}
	@Override public void tick() {}
	@Override public String getLoggableAddress(boolean logIPs) { return "leifbot"; }
	@Override public void disconnect(Component reason) {}
	@Override public void disconnect(DisconnectionDetails details) {}
	@Override public boolean isConnected() { return !closed; }
	@Override public boolean isConnecting() { return false; }
	@Override public void setReadOnly() {}

	@Override
	public void handleDisconnection() {
		if (closed || bot == null) return;
		closed = true;
		bot.connection.onDisconnect(new DisconnectionDetails(Component.literal("LeifBot entfernt")));
	}
}
