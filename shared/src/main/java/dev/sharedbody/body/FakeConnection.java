package dev.sharedbody.body;

import dev.sharedbody.mixin.ConnectionAccessor;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

/** A connection that goes nowhere: the body has no client, so every packet is dropped. */
public final class FakeConnection extends Connection {
	public FakeConnection() {
		super(PacketFlow.SERVERBOUND);
		((ConnectionAccessor) (Object) this).sharedbody$setChannel(new EmbeddedChannel());
	}

	@Override
	public void send(Packet<?> packet) {
	}

	@Override
	public void send(Packet<?> packet, ChannelFutureListener listener) {
	}

	@Override
	public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
	}

	@Override
	public boolean isConnected() {
		return true;
	}

	@Override
	public void handleDisconnection() {
	}
}
